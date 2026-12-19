/* 每 3 小時由 GitHub 自動執行：讀各來源最新消息，產出 news/latest.json 給 WebOS「最新消息」讀。
   來源：澎管處最新消息、澎管處首頁輪播、澎湖縣道路挖掘管理系統公告、麥當勞現正推出、麥味登最新訊息、Google 我的地圖新店家。
   每個來源只給最新的幾則（發布日期、標題、內容、連結），有效期與「每來源只列最新一則」由 WebOS 判斷。
   我的地圖只輸出試算表還沒有的店家名稱（不存地圖全部資料）。讀不到的來源保留上一次結果。 */
const fs=require('fs');
const OUT='news/latest.json';
const UA={'user-agent':'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36','accept-language':'zh-TW,zh;q=0.9'};
const S1='1LOr4_3ugTHvTIi4UIfgVz2atVFh2K32zh7YKrrHxTwk',MID='1MAMRSch4Z3mwk_f0QX1i-37kAMVCIHs';
async function get(u){const r=await fetch(u,{headers:UA,redirect:'follow'});if(!r.ok)throw new Error(u+' '+r.status);return r.text()}
const ent=s=>String(s||'').replace(/&nbsp;/g,' ').replace(/&amp;/g,'&').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&quot;/g,'"').replace(/&#39;/g,"'").replace(/&#(\d+);/g,(m,n)=>String.fromCharCode(+n));
const txt=s=>ent(String(s||'').replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>/gi,'').replace(/<br\s*\/?>/gi,' ').replace(/<[^>]+>/g,' ')).replace(/\s+/g,' ').trim();
const p2=n=>('0'+n).slice(-2);
const dk=(y,m,d)=>y+'/'+p2(m)+'/'+p2(d);
function roc(s){const m=/(\d{2,4})[\-\/.](\d{1,2})[\-\/.](\d{1,2})/.exec(s||'');if(!m)return'';let y=+m[1];if(y<1000)y+=1911;return dk(y,+m[2],+m[3])}
function abs(u,base){try{return new URL(ent(u),base).href}catch(e){return''}}

async function nsaNews(){const B='https://www.penghu-nsa.gov.tw/';
 const h=await get(B+'ActivitiesListC001210.aspx?appname=ActivitiesListC00121002');const L=[],re=/<div class="kf_div_tr kf_list">([\s\S]*?)kf_div_class[^>]*>([\s\S]*?)<\/div>/g;let m;
 while((m=re.exec(h))){const a=/<a[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/.exec(m[1]),d=/kf_div_date[^>]*>([\s\S]*?)<\/div>/.exec(m[1]);if(!a)continue;L.push({d:roc(d&&d[1]),t:txt(a[2]),u:abs(a[1],B),k:txt(m[2])})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);const R=L.slice(0,8);
 for(const o of R){try{const t=txt(await get(o.u)),esc=o.t.replace(/[.*+?^${}()|[\]\\]/g,'\\$&'),mm=new RegExp(esc+'\\s*\\d{2,3}-\\d{1,2}-\\d{1,2}').exec(t),i=mm?mm.index+mm[0].length:-1,j=i>=0?t.indexOf('QR Code',i):-1;let c=i>=0?t.slice(i,j>i?j:i+3000):'';c=c.replace(/^\s*\S{1,8}\s+\d+\s*/,'').trim();o.c=c.slice(0,1500)}catch(e){o.c=''}}
 return R}
async function nsaBanner(){const B='https://www.penghu-nsa.gov.tw/',h=await get(B),L=[],re=/<a[^>]*aBannerLink[^>]*>([\s\S]*?)<\/a>/g;let m;
 const all=h.slice(0);const tag=/<a([^>]*aBannerLink[^>]*)>([\s\S]*?)<\/a>/g;
 while((m=tag.exec(all))){const hr=/href="([^"]+)"/.exec(m[1]),im=/<img[^>]*src="([^"]+)"[^>]*alt="([^"]*)"/.exec(m[2])||/<img[^>]*alt="([^"]*)"[^>]*src="([^"]+)"/.exec(m[2]);if(!im)continue;
  const src=/src=/.test(im[0].split('alt=')[0])?im[1]:im[2],alt=/src=/.test(im[0].split('alt=')[0])?im[2]:im[1],f=/(\d{4})(\d\d)(\d\d)\d*\.\w+$/.exec(src);
  L.push({d:f?dk(+f[1],+f[2],+f[3]):'',t:txt(alt),u:hr?abs(hr[1],B):abs(src,B),k:'首頁輪播'})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);return L}
async function pipe(){const h=await get('https://pipegis.penghu.gov.tw/PHPub'),blk=/<div class="slideText"[\s\S]*?<\/ul>/.exec(h),L=[],seen={},re=/<li>([\s\S]*?)<\/li>/g;let m;
 if(!blk)throw new Error('pipegis 格式');
 while((m=re.exec(blk[0]))){const s=m[1],a=/<a[^>]*href="([^"]+)"/.exec(s),t=txt(s),mm=/^(\d{4}\/\d{1,2}\/\d{1,2})\s*([^:：]*)[:：]\s*([\s\S]*)$/.exec(t);if(!mm)continue;const k=mm[1]+mm[2];if(seen[k])continue;seen[k]=1;
  L.push({d:roc(mm[1]),t:mm[2].trim(),c:mm[3].trim(),show:mm[3].trim(),u:a?abs(a[1],'https://pipegis.penghu.gov.tw/'):'https://pipegis.penghu.gov.tw/PHPub',k:'道路公告'})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);return L}
async function mcd(){const B='https://www.mcdonalds.com',h=await get(B+'/tw/zh-tw/whats-hot.html'),L=[],seen={},re=/data-cmp-data-layer="([^"]*xdm:linkURL[^"]*)"/g;let m;
 while((m=re.exec(h))){let j;try{j=JSON.parse(ent(m[1]))}catch(e){continue}const o=j[Object.keys(j)[0]]||{},u=o['xdm:linkURL']||'';if(!/whats-hot\//.test(u)||seen[u])continue;seen[u]=1;
  const md=String(o['repo:modifyDate']||'').slice(0,10).replace(/-/g,'/'),f6=/whats-hot\/(20\d\d)(0[1-9]|1[0-2])[_A-Za-z]/.exec(u),f4=/whats-hot\/(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])[_A-Za-z]/.exec(u);let d=md;
  if(f6)d=dk(+f6[1],+f6[2],1);else if(f4&&md){let y=+md.slice(0,4);const c=dk(y,+f4[1],+f4[2]);if(c>md&&(new Date(c)-new Date(md))>60*864e5)y--;d=dk(y,+f4[1],+f4[2])}
  L.push({d:d,t:txt(o['dc:title']),c:txt(o['dc:description']),u:abs(u,B),k:'現正推出'})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);return L.slice(0,10)}
async function mwd(){const B='https://www.mwd.com.tw/',h=await get(B+'index.php?code=list&ids=18'),L=[],re=/<a href="([^"]*article_id=\d+[^"]*)"[^>]*>[\s\S]*?<h6>([\s\S]*?)<\/h6>\s*<span>([\s\S]*?)<\/span>/g;let m;
 while((m=re.exec(h))){const t=txt(m[2]),k=(/【([^】]+)】/.exec(t)||[])[1]||'';if(/優惠|活動|新品|商城|限定|限量|折|券|送|特價/.test(t))L.push({d:roc(m[3]),t:t,u:abs(m[1],B),k:k||'優惠活動'})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);const R=L.slice(0,6);
 for(const o of R){try{const t=txt(await get(o.u)),i=t.indexOf(o.t.replace(/^【[^】]+】/,''));o.c=i>=0?t.slice(i,i+800):''}catch(e){o.c=''}}
 return R}
/* 我的地圖新店家：和試算表 美食清單、其他店家、景點、廟宇、行程業者 比對，名稱相近或座標 80 公尺內算同一家 */
function csv(t){const R=[];let r=[],f='',q=false;for(let i=0;i<t.length;i++){const ch=t[i];if(q){if(ch=='"'){if(t[i+1]=='"'){f+='"';i++}else q=false}else f+=ch}else if(ch=='"')q=true;else if(ch==','){r.push(f);f=''}else if(ch=='\n'){r.push(f);R.push(r);r=[];f=''}else if(ch!='\r')f+=ch}if(f||r.length){r.push(f);R.push(r)}return R}
const nn=s=>String(s||'').replace(/[（(].*?[）)]/g,'').replace(/澎湖|馬公|門市|分店|總店|本店|店$/g,'').replace(/[\s\-－_．.·・、,，!！\/／｜|＆&]/g,'').toLowerCase();
function far(a,b){const R=6371e3,r=Math.PI/180,x=(b[1]-a[1])*r*Math.cos((a[0]+b[0])/2*r),y=(b[0]-a[0])*r;return Math.sqrt(x*x+y*y)*R}
async function mymap(){const k=await get('https://www.google.com/maps/d/kml?mid='+MID+'&forcekml=1');const S=[];
 for(const nm of['美食清單','其他店家','景點','廟宇','行程業者']){try{const R=csv(await get('https://docs.google.com/spreadsheets/d/'+S1+'/gviz/tq?tqx=out:csv&headers=1&sheet='+encodeURIComponent(nm)));const H=R[0]||[],ni=H.findIndex(x=>/^(名稱|店名|景點名稱|廟宇名稱|廟名|業者名稱)$/.test(x.trim())),la=H.findIndex(x=>/Latitude|緯度/i.test(x)),lo=H.findIndex(x=>/Longitude|經度/i.test(x));
  R.slice(1).forEach(r=>{const n=ni>=0?r[ni]:r[3];if(!n)return;S.push({n:nn(n),p:la>=0&&lo>=0&&+r[la]&&+r[lo]?[+r[la],+r[lo]]:null})})}catch(e){}}
 if(S.length<50)throw new Error('試算表讀不到');
 const L=[],fre=/<Folder>\s*<name>([\s\S]*?)<\/name>([\s\S]*?)<\/Folder>/g;let f;
 while((f=fre.exec(k))){const lay=txt(f[1]);if(/元宵/.test(lay))continue;const pre=/<Placemark>([\s\S]*?)<\/Placemark>/g;let p;
  while((p=pre.exec(f[2]))){const n=txt((/<name>([\s\S]*?)<\/name>/.exec(p[1])||[])[1]).replace(/^<!\[CDATA\[|\]\]>$/g,''),c=/<coordinates>\s*([\d.\-]+),([\d.\-]+)/.exec(p[1]);if(!n)continue;const pt=c?[+c[2],+c[1]]:null,x=nn(n);
   const hit=S.some(s=>s.n&&x&&(s.n==x||s.n.length>=2&&x.indexOf(s.n)>=0||x.length>=2&&s.n.indexOf(x)>=0)||pt&&s.p&&far(pt,s.p)<80);
   if(!hit)L.push({d:'',t:n,k:lay,u:pt?'https://www.google.com/maps/search/?api=1&query='+pt[0]+','+pt[1]:''})}}
 return L}
(async()=>{let old={};try{old=JSON.parse(fs.readFileSync(OUT,'utf8'))}catch(e){}
 const SRC=[['nsa','澎管處最新消息',nsaNews],['nsab','澎管處首頁輪播',nsaBanner],['pipe','道路公告',pipe],['mcd','麥當勞',mcd],['mwd','麥味登',mwd],['map','我的地圖新店家',mymap]];
 const out={src:{}};
 for(const [id,name,fn] of SRC){try{const L=await fn();out.src[id]={name:name,items:L};console.log(name,L.length,L[0]?L[0].d+' '+L[0].t:'')}catch(e){console.log(name,'讀不到',String(e));if(old.src&&old.src[id])out.src[id]=old.src[id]}}
 const same=JSON.stringify(out.src)===JSON.stringify(old.src||{});
 out.at=same&&old.at?old.at:new Date(Date.now()+8*3600e3).toISOString().slice(0,16).replace('T',' ');
 fs.mkdirSync('news',{recursive:true});fs.writeFileSync(OUT,JSON.stringify(out))})();
