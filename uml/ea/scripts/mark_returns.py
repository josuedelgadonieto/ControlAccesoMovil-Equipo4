"""Marks sequence return messages in the .qea (SQLite) file.

EA's COM interface has no property for "Is Return", so the builder writes the
connector ids and this script sets t_connector.PDATA4 = '1' while EA is closed.
Usage: python mark_returns.py <model.qea> <sequence_returns.txt>
"""
import sqlite3
import sys

model, ids_file = sys.argv[1], sys.argv[2]
ids = [int(x) for x in open(ids_file, encoding="utf-8-sig").read().strip().split(",") if x.strip()]
con = sqlite3.connect(model)
with con:
    con.executemany("UPDATE t_connector SET PDATA4 = '1' WHERE Connector_ID = ?", [(i,) for i in ids])
con.close()
print(f"return messages marked: {len(ids)}")
