"""Generate SQL for the reviewed Dec 17 local demo snapshot. Does not modify either DB."""
import datetime as dt
import json
import sqlite3
import sys
from pathlib import Path

def value(x):
    if x is None:
        return 'NULL'
    return "CONVERT(0x" + str(x).encode().hex() + " USING utf8mb4) COLLATE utf8mb4_unicode_ci" if str(x) else "''"

def local(stamp):
    return dt.datetime.fromisoformat(stamp.replace('Z','+00:00')).astimezone(
        dt.timezone(dt.timedelta(hours=8))).strftime('%Y-%m-%d %H:%M:%S')

db = sqlite3.connect(Path(sys.argv[1]).resolve().as_uri() + '?mode=ro', uri=True)
state = json.loads(db.execute('SELECT payload FROM demo_state WHERE id=1').fetchone()[0])
rows = [r for r in state['requisitions'] if not r['id'].startswith('historic-')]
if len(rows) != 14 or len(state['losses']) != 2:
    raise ValueError('Snapshot changed. Review before merging.')
print("START TRANSACTION; SET @merged=0;")
for r in rows:
    demo = r['id'].startswith('demo-')
    if demo and len(r['history']) == 1:
        continue
    if r['date'] != '2026-12-17' or r['status'] not in ('pending','approved','returned'):
        raise ValueError('Unexpected demo entry')
    for h in r['history']:
        h['at'] = local(h['at']).replace(' ', 'T')
    history = value(json.dumps(r['history'],ensure_ascii=False))
    ident, dept, day, item, qty, unit, status, note = [
        value(r[k]) for k in ('id','department','date','itemName','quantity','unit','status','note')]
    user = value(r['accountId'].replace('staff-', 'staff'))
    time = value(local(r['submittedAt']))
    actor = f"u.username={user} AND u.deleted=0 AND s.station_name={dept} AND s.deleted=0"
    if demo:
        # demo-2 has a deliberately corrected note in the main seed. Keep it.
        if r['id'] == 'demo-2' and r['note'] == '九孔，个头均匀':
            note = value('个头均匀')
        old = 'returned' if r['id']=='demo-7' else 'pending'
        print(f"""UPDATE pur_req_entry e JOIN sys_user u ON u.id=e.account_id JOIN sys_station s ON s.id=u.station_id
 SET e.status={status},e.history_json={history},e.submitted_at={time}
 WHERE e.id={ident} AND e.deleted=0 AND e.status='{old}' AND JSON_LENGTH(e.history_json)=1
 AND e.biz_date={day} AND e.station_name={dept} AND e.item_name={item} AND e.quantity={qty}
 AND e.unit={unit} AND e.note={note} AND {actor};""")
    else:
        props = ','.join(value(r[k]) for k in ('itemNumber','sourceRow','category','supplier','itemName','quantity','unit','note','person'))
        print(f"""INSERT INTO pur_req_entry (id,biz_date,station_name,item_number,source_row,category_name,
 supplier_name,item_name,quantity,unit,note,person_name,account_id,status,submitted_at,history_json)
 SELECT {ident},{day},{dept},{props},u.id,{status},{time},{history}
 FROM sys_user u JOIN sys_station s ON s.id=u.station_id WHERE {actor}
 AND NOT EXISTS (SELECT 1 FROM pur_req_entry WHERE id={ident});""")
    print("SET @merged=@merged+ROW_COUNT();")
print("""SELECT @merged AS changed;
UPDATE pur_kitchen_clock SET updated_at=NOW(3) WHERE id=1 AND @merged>0;
SET @finish=IF(@merged=9,'COMMIT','ROLLBACK');
PREPARE finish FROM @finish; EXECUTE finish; DEALLOCATE PREPARE finish;
SELECT status,COUNT(*) FROM pur_req_entry WHERE id NOT LIKE 'historic-%' GROUP BY status;""")
