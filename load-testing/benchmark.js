import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate } from 'k6/metrics';
import exec from 'k6/execution';
import { SharedArray } from 'k6/data';
const f=JSON.parse(open('./results/fixture.json'));
const users=new SharedArray('users',()=>f.users);
const mode=__ENV.MODE||'read', n=Number(__ENV.USERS||10), rate=Number(__ENV.RATE||100), round=Number(__ENV.ROUND||0);
const base=__ENV.BASE_URL||'http://localhost:8080';
const wins=new Counter('reservation_wins'), conflicts=new Counter('reservation_conflicts'), admitted=new Counter('admitted'), waiting=new Counter('waiting'), limited=new Counter('rate_limited'), valid=new Rate('valid_response');
if(mode!=='read' && n>users.length) throw Error('Not enough fixture users');
if(mode==='contention' && !f.seats[round]) throw Error('Missing round seat');
export const options={scenarios:{test:mode==='read'?{executor:'constant-arrival-rate',rate,timeUnit:'1s',duration:__ENV.DURATION||'60s',preAllocatedVUs:n,maxVUs:Number(__ENV.MAX_VUS||Math.max(n,100))}:{executor:'per-vu-iterations',vus:n,iterations:1,maxDuration:'90s'}},thresholds:{valid_response:['rate==1'],...(mode==='read'?{http_req_duration:['p(99)<300'],dropped_iterations:['count==0']} : mode==='contention'?{reservation_wins:['count==1']}:{})}};
export default function(){
 if(mode==='read'){const r=http.get(`${base}/api/shows/${f.readShow}/seats`);valid.add(r.status===200);check(r,{'seat map 200':x=>x.status===200});return;}
 const u=users[exec.vu.idInTest-1]; const headers={'Authorization':`Bearer ${u.accessToken}`,'Content-Type':'application/json'};
 if(mode==='queue'){
 const token=`00000000-0000-4000-8000-${String(u.userId).padStart(12,'0')}`;
 const r=http.post(`${base}/api/shows/${f.queueShow}/waiting-room`,JSON.stringify({userId:u.userId,token}),{headers});
 let status=r.status===200?r.json('status'):''; admitted.add(status==='ADMITTED'?1:0);waiting.add(status==='WAITING'?1:0);limited.add(r.status===429?1:0);valid.add(status==='ADMITTED'||status==='WAITING'||r.status===429);return;
 }
 const r=http.post(`${base}/api/bookings`,JSON.stringify({userId:u.userId,showSeatId:f.seats[round]}),{headers});wins.add(r.status===201?1:0);conflicts.add(r.status===409?1:0);valid.add(r.status===201||r.status===409);
}
