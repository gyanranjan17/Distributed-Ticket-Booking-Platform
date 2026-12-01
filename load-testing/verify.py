"""Read-only PostgreSQL invariant check for all fixture contention seats."""
import json, subprocess, os
f=json.load(open('load-testing/results/fixture.json')); ids=','.join(str(int(x)) for x in f['seats'])
sql=f"SELECT show_seat_id,count(*) FROM bookings WHERE show_seat_id IN ({ids}) GROUP BY show_seat_id HAVING count(*) FILTER (WHERE status IN ('PENDING','CONFIRMED'))>1 OR count(*)>1;"
env=dict(os.environ,MSYS_NO_PATHCONV='1')
r=subprocess.run(['docker','exec','flashseat-postgres','psql','-U','flashseat_user','-d','flashseat','-At','-v','ON_ERROR_STOP=1','-c',sql],capture_output=True,text=True,check=True,env=env)
if r.stdout.strip(): raise SystemExit('Duplicate booking rows: '+r.stdout)
print('PASS: no duplicate booking rows on fresh contention seats')
