"""Create isolated local benchmark fixtures. Output contains bearer tokens; never commit it."""
import argparse, concurrent.futures, datetime, getpass, json, pathlib, urllib.request, uuid
p=argparse.ArgumentParser(); p.add_argument('--users',type=int,default=50); p.add_argument('--runs',type=int,default=51); p.add_argument('--seats',type=int,default=200); a=p.parse_args()
assert 1<=a.users<=5000 and 1<=a.runs<=100 and 1<=a.seats<=1000
base='http://localhost:8080'; suffix=uuid.uuid4().hex

def call(path,data=None,token=None):
    headers={'Content-Type':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    req=urllib.request.Request(base+path,data=json.dumps(data).encode() if data is not None else None,headers=headers)
    with urllib.request.urlopen(req,timeout=60) as r: return json.load(r)
admin=call('/api/auth/login',{'email':'admin-smoke@flashseat.local','password':getpass.getpass('Local admin password: ')})['accessToken']
event=call('/api/events',{'name':'Benchmark '+suffix,'venue':'Local benchmark','totalSeats':max(a.runs,((a.seats+9)//10)*10)},admin)
start=datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None)+datetime.timedelta(days=3)
def show():
    return call(f"/api/events/{event['id']}/shows",{'startTime':start.isoformat(timespec='seconds'),'endTime':(start+datetime.timedelta(hours=2)).isoformat(timespec='seconds')},admin)['id']
# Separate shows avoid waiting-room state sharing.
contention=show(); read=show(); queue=show()
for sid,count in [(contention,a.runs),(read,a.seats)]:
    call(f'/api/admin/shows/{sid}/seats',{'rows':count if count<=100 else 1,'seatsPerRow':1 if count<=100 else count//10,'price':100},admin) if count<=100 else call(f'/api/admin/shows/{sid}/seats',{'rows':10,'seatsPerRow':(count+9)//10,'price':100},admin)
def register(i):
    return call('/api/auth/register',{'email':f'bench-{suffix}-{i}@example.com','password':uuid.uuid4().hex+'Aa1!'})
with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool: users=list(pool.map(register,range(a.users)))
fixture={'users':[{'userId':u['userId'],'accessToken':u['accessToken']} for u in users],'contentionShow':contention,'readShow':read,'queueShow':queue,'seats':[s['id'] for s in call(f'/api/shows/{contention}/seats')],'eventId':event['id']}
pathlib.Path('load-testing/results').mkdir(exist_ok=True); pathlib.Path('load-testing/results/fixture.json').write_text(json.dumps(fixture)); print('Fixture created:',event['id'], 'users:',len(users))
