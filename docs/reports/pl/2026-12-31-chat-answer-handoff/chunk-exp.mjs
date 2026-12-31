// 지어낸 시험 규정으로 청킹 방식과 점수 하한을 비교한다. 벡터 검색만 잰다. ES와 LLM은 쓰지 않는다.
import fs from 'fs';
// 저장소 루트에서 실행한다: node <이 파일>
const R='./policy-chat-backend/src/test/resources/no-guess/';
const reg=JSON.parse(fs.readFileSync(R+'regulations.json')),q0=JSON.parse(fs.readFileSync(R+'questions-tuning.json'));
const qs=Array.isArray(q0)?q0:q0.questions;
const embed=async t=>{const o=[];for(let i=0;i<t.length;i+=4){const r=await(await fetch('http://localhost:11434/api/embed',{method:'POST',body:JSON.stringify({model:'bge-m3',input:t.slice(i,i+4),truncate:false})})).json();if(!r.embeddings)throw Error(JSON.stringify(r));o.push(...r.embeddings)}return o};
const skip=new Set(['old-lodging','old-daily','old-claim','w-remote-next','w-overtime-old']);
const fine=[],page=[],bare=[];
for(const b of reg.boards)for(const p of b.posts){const c=p.chunks.filter(x=>!skip.has(x.key)&&x.content);
 for(const x of c){fine.push({keys:[x.key],len:x.content.length,text:`게시판: ${b.name}\n${x.breadcrumb?`카테고리: ${x.breadcrumb}\n`:''}제목: ${x.clauseNo??''} ${x.title}\n본문: ${x.content}`});}
 for(let i=0;i<c.length;i+=3){const g=c.slice(i,i+3);const body=g.map(x=>`${x.title}\n${x.content}`).join('\n');page.push({keys:g.map(x=>x.key),len:body.length,text:`게시판: ${b.name}\n제목: ${g[0].title}\n본문: ${body}`});}}
const t0=Date.now();const [F,P,Q]=[await embed(fine.map(x=>x.text)),await embed(page.map(x=>x.text)),await embed(qs.map(x=>x.question))];
const dot=(a,b)=>{let d=0,x=0,y=0;for(let i=0;i<a.length;i++){d+=a[i]*b[i];x+=a[i]**2;y+=b[i]**2}return(1+d/Math.sqrt(x*y))/2};
const run=(name,D,V)=>{const has=['PRESENT','DIFFERENT_TERM'],rows=qs.map((q,i)=>{const r=V.map((v,j)=>[dot(Q[i],v),j]).sort((a,b)=>b[0]-a[0]);return{q,top:r[0][0],r}});
 const pr=rows.filter(x=>has.includes(x.q.group)&&(x.q.expectedChunks||[]).length),no=rows.filter(x=>['ABSENT','UNRELATED'].includes(x.q.group));
 const rec=k=>pr.filter(x=>{const s=new Set(x.r.slice(0,k).flatMap(y=>D[y[1]].keys));return x.q.expectedChunks.every(e=>s.has(e))}).length;
 const bud=B=>pr.filter(x=>{let n=0;const s=new Set();for(const y of x.r){n+=D[y[1]].len;if(n>B)break;D[y[1]].keys.forEach(k=>s.add(k))}return x.q.expectedChunks.every(e=>s.has(e))}).length;
 console.log(`\n${name}: 청크 ${D.length}, 평균 ${Math.round(D.reduce((a,x)=>a+x.len,0)/D.length)}자, 답 있는 질문 ${pr.length}, 없는·관계없는 ${no.length}`);
 console.log('재현율 @1/@2/@3/@5/@10',[1,2,3,5,10].map(rec).join(' / '),'| 같은 글자 예산 300/600/900자',[300,600,900].map(bud).join(' / '),'| top5 평균 글자',Math.round(pr.reduce((a,x)=>a+x.r.slice(0,5).reduce((s,y)=>s+D[y[1]].len,0),0)/pr.length));
 const rg=a=>{const s=a.map(x=>x.top).sort((x,y)=>x-y);return `${s[0].toFixed(3)}~${s.at(-1).toFixed(3)} 중앙 ${s[s.length>>1].toFixed(3)}`};console.log('1위 점수 있는',rg(pr),'| 없는',rg(no));
 for(const f of[.60,.65,.67,.70,.75,.80,.85,.90,.95])console.log(`하한 ${f.toFixed(2)}: 있는 통과 ${pr.filter(x=>x.top>=f).length}/${pr.length}, 없는 통과 ${no.filter(x=>x.top>=f).length}/${no.length}`)};
run('조 단위(부모·제목 있음)',fine,F);run('페이지 흉내(3개씩 합침)',page,P);console.log('초',(Date.now()-t0)/1000);
