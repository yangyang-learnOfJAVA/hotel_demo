-- Match the existing 32-character delivery unit field. Existing allocations remain intact.
ALTER TABLE pur_kitchen_alloc MODIFY COLUMN unit VARCHAR(32) NOT NULL;
