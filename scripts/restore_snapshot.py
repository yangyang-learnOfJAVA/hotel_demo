"""Restore the bundled 2026-12-17 hotel demo snapshot into an empty MySQL 8 database."""
import argparse
import getpass
import gzip
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys


SNAPSHOT = Path(__file__).resolve().parents[1] / "sql" / "snapshots" / "hotel-20261217.sql.gz"
SHA256 = "231e076991d55a1a27cd5e93c770c98a77329c010573611e81aeaf4f52d5832e"
CHECKS = {
    "tables": ("COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", 39),
    "users": ("COUNT(*) FROM sys_user", 12),
    "stations": ("COUNT(*) FROM sys_station", 8),
    "catalog": ("COUNT(*) FROM pur_catalog_item", 8743),
    "requests": ("COUNT(*) FROM pur_req_entry", 728),
    "history": ("COUNT(*) FROM pur_req_entry WHERE id LIKE 'historic-%'", 714),
    "request_links": ("""COUNT(*) FROM pur_req_entry e JOIN sys_user u ON e.account_id=u.id
        JOIN sys_station s ON s.id=u.station_id AND s.station_name=e.station_name
        WHERE JSON_VALID(e.history_json)""", 728),
    "losses": ("COUNT(*) FROM pur_food_loss", 2),
    "items": ("COUNT(*) FROM inv_item", 505),
    "ledger": ("COUNT(*) FROM inv_stock_ledger", 499),
    "ledger_links": ("""COUNT(*) FROM inv_stock_ledger l JOIN inv_item i
        ON l.item_id=i.id AND l.closing_qty=i.quantity""", 499),
    "inbounds": ("COUNT(*) FROM inv_stock_inbound", 28),
    "closing_qty": ("SUM(closing_qty)=147530 FROM inv_stock_ledger", 1),
    "receipt_amount": ("SUM(receipt_amount)=9660.20 FROM inv_stock_inbound", 1),
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--snapshot", type=Path, default=SNAPSHOT,
                        help="Alternate path to the same verified snapshot")
    parser.add_argument("--database", required=True, help="Existing empty project database")
    parser.add_argument("--container", help="Compose MySQL container, e.g. hotel-mysql")
    parser.add_argument("--mysql", default="mysql", help="Local MySQL client executable")
    parser.add_argument("--port", type=int, default=3307)
    parser.add_argument("--user", default="hotel")
    args = parser.parse_args()
    if not re.fullmatch(r"hotel_[A-Za-z0-9_]{1,58}", args.database):
        parser.error("Use a project database named hotel_*.")
    if not args.snapshot.is_file():
        parser.error(f"Missing snapshot: {args.snapshot}")
    data = args.snapshot.read_bytes()
    if hashlib.sha256(data).hexdigest() != SHA256:
        parser.error("Snapshot SHA-256 mismatch. No changes made.")
    sql = gzip.decompress(data)

    env = os.environ.copy()
    if args.container:
        if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_.-]*", args.container):
            parser.error("Invalid container name.")
        command = ["docker", "exec", "-i", args.container, "sh", "-ec",
                   'export MYSQL_PWD="${MYSQL_PASSWORD:?}"; exec mysql --no-defaults --user=hotel "$@"',
                   "restore"]
    else:
        env["MYSQL_PWD"] = env.get("MYSQL_PASSWORD") or getpass.getpass("MySQL password: ")
        command = [args.mysql, "--no-defaults", "--protocol=TCP", "--host=127.0.0.1",
                   f"--port={args.port}", f"--user={args.user}"]
    command += ["--batch", "--skip-column-names", "--binary-mode", "--default-character-set=utf8mb4",
                f"--database={args.database}"]

    def execute(statement):
        # Never print SQL rows or passwords on failure.
        result = subprocess.run(command, input=statement, capture_output=True, env=env)
        if result.returncode:
            error = re.search(rb"ERROR [0-9]+", result.stderr)
            code = error.group().decode() if error else f"exit {result.returncode}"
            raise SystemExit(f"MySQL failed ({code}). Check connection and target schema before retrying.")
        return result.stdout.strip()

    if execute(b"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE();") != b"0":
        parser.error("Refusing non-empty database. No changes made.")
    execute(sql)
    query = "SELECT " + ", ".join(f"(SELECT {expr})" for expr, _ in CHECKS.values()) + ";"
    actual = execute(query.encode()).split(b"\t")
    if actual != [str(n).encode() for _, n in CHECKS.values()]:
        raise SystemExit("Snapshot verification failed. Keep this database offline and inspect it.")
    print(f"Verified {args.database}: 728 requests, 505 items, 499 ledger rows, 28 inbounds.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, EOFError) as error:
        sys.exit(str(error))
