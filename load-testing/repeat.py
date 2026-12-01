import argparse, subprocess, os, json, pathlib
p=argparse.ArgumentParser();p.add_argument('--users',type=int,default=50);p.add_argument('--runs',type=int,default=51);a=p.parse_args()
f=json.load(open('load-testing/results/fixture.json')); assert a.runs<=len(f['seats'])
for i in range(a.runs):
    print(f'Round {i+1}/{a.runs}',flush=True)
    subprocess.run(['k6','run','--summary-export',f'load-testing/results/round-{i}.json','load-testing/benchmark.js'],env=dict(os.environ,MODE='contention',USERS=str(a.users),ROUND=str(i)),check=True)
    subprocess.run(['python','load-testing/verify.py'],check=True)
print('All rounds passed')
