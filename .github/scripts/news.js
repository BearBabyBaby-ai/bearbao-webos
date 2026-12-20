/* 每天 00:01、12:01（台灣時間）由 GitHub 自動執行：讀各來源最新消息，產出 news/latest.json 給 WebOS「最新消息」讀。
   來源：澎管處最新消息、澎管處首頁輪播、澎湖縣道路挖掘管理系統公告、麥味登最新訊息、Google 我的地圖新店家。
   每個來源只給最新的幾則（發布日期、標題、內容、連結），有效期與「每來源只列最新一則」由 WebOS 判斷。
   我的地圖只輸出試算表還沒有的店家名稱（不存地圖全部資料）。讀不到的來源保留上一次結果。
   2026/12/20 新增：公務單位工作表每列的官網與 FB（兩個都有就都讀、只有一個就讀一個；澎湖縣政府只讀 FB；同網址只讀一次），另加澎湖花火節 FB。 */
const fs=require('fs');
const OUT='news/latest.json';
const UA={'user-agent':'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36','accept-language':'zh-TW,zh;q=0.9'};
const S1='1LOr4_3ugTHvTIi4UIfgVz2atVFh2K32zh7YKrrHxTwk',MID='1MAMRSch4Z3mwk_f0QX1i-37kAMVCIHs';
async function get(u,n){try{const r=await fetch(u,{headers:UA,redirect:'follow'});if(!r.ok)throw new Error(u+' '+r.status);return r.text()}catch(e){const c=e.cause&&e.cause.code;if((n||0)<2&&/ECONNRESET|UND_ERR_SOCKET|EPIPE/.test(c||'')){await new Promise(r=>setTimeout(r,3000));return get(u,(n||0)+1)}throw e}}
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
async function nsaBanner(){const B='https://www.penghu-nsa.gov.tw/',h=await get(B),L=[],tag=/<a([^>]*aBannerLink[^>]*)>([\s\S]*?)<\/a>/g;let m;
 const at=(s,n)=>{const r=new RegExp(n+'\\s*=\\s*(["\'])([^"\']*)\\1','i').exec(s);return r?r[2]:''};
 while((m=tag.exec(h))){const im=/<img\b[^>]*>/i.exec(m[2]);if(!im)continue;const src=at(im[0],'src'),alt=at(im[0],'alt'),hr=at(m[1],'href'),f=/(\d{4})(\d\d)(\d\d)\d*\.\w+$/.exec(src);
  L.push({d:f?dk(+f[1],+f[2],+f[3]):'',t:txt(alt),u:hr?abs(hr,B):abs(src,B),k:'首頁輪播'})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);return L}
async function pipe(){const h=await get('https://pipegis.penghu.gov.tw/PHPub'),blk=/<div class="slideText"[\s\S]*?<\/ul>/.exec(h),L=[],seen={},re=/<li>([\s\S]*?)<\/li>/g;let m;
 if(!blk)throw new Error('pipegis 格式');
 while((m=re.exec(blk[0]))){const s=m[1],a=/<a[^>]*href="([^"]+)"/.exec(s),t=txt(s),mm=/^(\d{4}\/\d{1,2}\/\d{1,2})\s*([^:：]*)[:：]\s*([\s\S]*)$/.exec(t);if(!mm)continue;const k=mm[1]+mm[2];if(seen[k])continue;seen[k]=1;
  L.push({d:roc(mm[1]),t:mm[2].trim(),c:mm[3].trim(),show:mm[3].trim(),u:a?abs(a[1],'https://pipegis.penghu.gov.tw/'):'https://pipegis.penghu.gov.tw/PHPub',k:'道路公告'})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);return L}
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

/* ---- 公務單位官網：首頁與 RSS 找有日期的消息連結 ---- */
const today=new Date(Date.now()+8*3600e3).toISOString().slice(0,10).replace(/-/g,'/');
function dAdd(k,n){const d=new Date(k.replace(/\//g,'-')+'T00:00:00Z');d.setUTCDate(d.getUTCDate()+n);return d.toISOString().slice(0,10).replace(/-/g,'/')}
const DRE=/(?:^|[^\d])((?:20\d\d|1[01]\d)\s*[\/\-.年]\s*\d{1,2}\s*[\/\-.月]\s*\d{1,2})(?!\d)/;
function dOf(s){const m=DRE.exec(s||'');if(!m)return'';const v=m[1].replace(/\s/g,'').split(/[\/\-.年月]/).map(Number);let y=v[0];if(y<1000)y+=1911;if(v[1]<1||v[1]>12||v[2]<1||v[2]>31)return'';return dk(y,v[1],v[2])}
const NAV=/^(更多|more|詳全文|閱讀更多|首頁|回首頁|上一頁|下一頁|下一則|上一則|網站導覽|english|rss)/i;
function siteOf(u){try{return new URL(u).hostname.replace(/^www\./,'')}catch(e){return''}}
const JUNK=/另開|開新視窗|新視窗|標章|請點此|點此連結|無障礙|隱私權|著作權|政府網站資料開放/;
async function siteNews(url){const h=await get(url),L=[],seen={},base=new URL(url),site=siteOf(url),bpath=/\.[a-z0-9]+$/i.test(base.pathname)?base.pathname.replace(/\/[^\/]*$/,''):base.pathname.replace(/\/$/,'');
 const local=/penghu|^ph|\.ph|mkport/i.test(base.hostname)||/\/(ph|penghu)/i.test(base.pathname);
 const ok=(u,t)=>{const hs=siteOf(u);if(!hs||!(hs==site||hs.endsWith('.'+site)))return false;if(/\/(ph|penghu)/i.test(base.pathname)&&bpath.length>1&&(new URL(u).hostname!=base.hostname||new URL(u).pathname.indexOf(bpath)!=0))return false;if(!local&&!/澎湖|馬公/.test(t))return false;return true};
 const rss=/<link[^>]+type=["']application\/(?:rss|atom)\+xml["'][^>]*href=["']([^"']+)["']/i.exec(h);
 if(rss){try{const x=await get(abs(rss[1],url));const re=/<(item|entry)\b[\s\S]*?<\/\1>/g;let m;while((m=re.exec(x))){const it=m[0],t=txt((/<title[^>]*>([\s\S]*?)<\/title>/.exec(it)||[])[1]).replace(/^<!\[CDATA\[|\]\]>$/g,''),l=(/<link[^>]*>([^<]+)<\/link>/.exec(it)||/<link[^>]*href=["']([^"']+)/.exec(it)||[])[1]||'',pd=(/<(?:pubDate|updated|published|dc:date)[^>]*>([^<]+)</.exec(it)||[])[1]||'';let d=dOf(pd);if(!d&&pd){const D=new Date(pd);if(!isNaN(D))d=new Date(D.getTime()+8*3600e3).toISOString().slice(0,10).replace(/-/g,'/')}if(t&&d&&!seen[t]&&!JUNK.test(t)&&ok(abs(l.trim(),url),t)){seen[t]=1;L.push({d,t,u:abs(l.trim(),url),k:'官網'})}}}catch(e){}}
 const re=/<a\b([^>]*)>([\s\S]*?)<\/a>/gi;let m;
 while((m=re.exec(h))){const at=m[1],hr=(/href\s*=\s*["']([^"']+)["']/i.exec(at)||[])[1]||'';if(!hr||/^(?:#|javascript:|mailto:|tel:)/i.test(hr))continue;
  let t=txt(m[2]);const tt=(/title\s*=\s*["']([^"']+)["']/i.exec(at)||[])[1];if((!t||t.length<6)&&tt)t=txt(tt);t=t.replace(DRE,' ').replace(/[（(]\s*另開新?視窗\s*[)）]|,?另開視窗/g,'').replace(/\s+/g,' ').trim();
  if(!t||t.length<6||t.length>150||!/[\u4e00-\u9fff]/.test(t)||NAV.test(t)||JUNK.test(t)||!ok(abs(hr,url),t))continue;
  const p=m.index,e=p+m[0].length;let d=dOf(txt(m[2]));
  if(!d){const bs=Math.max(h.lastIndexOf('<li',p),h.lastIndexOf('<tr',p)),be1=h.indexOf('</li>',e),be2=h.indexOf('</tr>',e),be=Math.min(be1<0?1e9:be1,be2<0?1e9:be2);if(bs>=0&&be<1e9&&be-bs<2500)d=dOf(txt(h.slice(bs,be)))}
  if(!d){const a=txt(h.slice(e,e+260)).slice(0,60),b=txt(h.slice(Math.max(0,p-260),p)).slice(-40);d=dOf(a)||dOf(b)}
  if(!d||d>dAdd(today,60)||d<dAdd(today,-400))continue;if(seen[t])continue;seen[t]=1;L.push({d,t,u:abs(hr,url),k:'官網'})}
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);const R=L.slice(0,5);
 for(const o of R.slice(0,3)){try{if(!/^https?:/.test(o.u)||/\.(pdf|docx?|xlsx?|odt|zip|jpe?g|png)(\?|$)/i.test(o.u))continue;const t=txt(await get(o.u)),i=t.lastIndexOf(o.t.slice(0,12));o.c=i>=0?t.slice(i,i+600):''}catch(e){}}
 return R}
/* ---- FB 粉專：讀 FB 粉專外掛頁面（不用登入）的最近貼文 ---- */
async function fbNews(url){const u='https://www.facebook.com/plugins/page.php?href='+encodeURIComponent(url)+'&tabs=timeline&width=500&height=2000&small_header=true&adapt_container_width=true&hide_cover=true&show_facepile=false&locale=zh_TW';
 const h=await get(u),L=[],seen={},re=/data-utime="(\d+)"/g;let m;
 while((m=re.exec(h))){const d=new Date(+m[1]*1000+8*3600e3).toISOString().slice(0,10).replace(/-/g,'/'),seg=h.slice(m.index,m.index+12000),uc=/class="[^"]*userContent[^"]*"[^>]*>([\s\S]*?)<\/div>\s*<\/div>/.exec(seg)||/<p>([\s\S]*?)<\/p>/.exec(seg);
  const full=txt(uc?uc[1]:''),t=full.slice(0,60);if(!t||seen[t])continue;seen[t]=1;const lk=(/href="(https:\/\/www\.facebook\.com\/[^"]*\/(?:posts|photos|videos)\/[^"]+)"/.exec(h.slice(Math.max(0,m.index-3000),m.index+200))||[])[1]||url;
  L.push({d,t:t+(full.length>60?'…':''),c:full.slice(0,600),u:ent(lk).split('?')[0],k:'FB'})}
 if(!L.length)throw new Error('FB 沒有讀到貼文 len='+h.length);
 L.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);return L.slice(0,5)}
async function govList(){const R=csv(await get('https://docs.google.com/spreadsheets/d/'+S1+'/gviz/tq?tqx=out:csv&headers=1&sheet='+encodeURIComponent('公務單位'))),H=R[0]||[],ix=n=>H.findIndex(x=>x.trim()==n);
 const iN=ix('名稱'),iC=ix('主類別'),iF=ix('FB'),iW=ix('官網'),by={},ord=[];
 R.slice(1).forEach(r=>{const n=(r[iN]||'').trim();if(!n)return;const cat=(r[iC]||'').trim(),fb=(r[iF]||'').trim(),w=(r[iW]||'').trim();
  const add=(url,kind)=>{if(!/^https?:\/\//.test(url))return;const key=kind+'|'+url.replace(/^http:/,'https:').replace(/\/$/,'');if(!by[key]){by[key]={url,kind,names:[],cat};ord.push(key)}if(by[key].names.indexOf(n)<0)by[key].names.push(n)};
  if(fb)add(fb,'fb');if(w&&n!='澎湖縣政府')add(w,'web')});
 add2('https://www.facebook.com/phfireworks','fb','澎湖花火節','活動');
 function add2(url,kind,n,cat){const key=kind+'|'+url;if(!by[key]){by[key]={url,kind,names:[n],cat};ord.push(key)}}
 return ord.map(k=>by[k])}
async function pool(L,n,fn){let i=0;const W=Array.from({length:n},async()=>{while(i<L.length){const j=i++;await fn(L[j],j)}});await Promise.all(W)}
(async()=>{let old={};try{old=JSON.parse(fs.readFileSync(OUT,'utf8'))}catch(e){}
 const SRC=[['nsa','澎管處最新消息',nsaNews],['nsab','澎管處首頁輪播',nsaBanner],['pipe','道路公告',pipe],['mwd','麥味登',mwd],['map','我的地圖新店家',mymap]];
 const out={src:{}};
 for(const [id,name,fn] of SRC){try{const L=await fn();out.src[id]={name:name,items:L};console.log(name,L.length,L[0]?L[0].d+' '+L[0].t:'')}catch(e){console.log(name,'讀不到',String(e));if(old.src&&old.src[id])out.src[id]=old.src[id]}}
 /* 公務單位：澎管處官網已由上面兩個來源處理（含遊客中心頁），澎管處 FB 併入「澎管處最新消息」 */
 let G=[];try{G=await govList();console.log('公務單位網址',G.length)}catch(e){console.log('公務單位清單讀不到',String(e))}
 await pool(G,6,async(g)=>{const nm=g.names.join('、'),isNsa=/penghu-nsa\.gov\.tw/.test(g.url),key=(g.kind=='fb'?'fb:':'web:')+g.url.replace(/^https?:\/\//,'').replace(/\/$/,'');
  if(isNsa&&g.kind=='web')return;
  try{const L=g.kind=='fb'?await fbNews(g.url):await siteNews(g.url);
   if(isNsa&&g.kind=='fb'&&out.src.nsa){const S=out.src.nsa.items,has=t=>S.some(x=>x.t.slice(0,12)==t.slice(0,12));L.forEach(o=>{if(!has(o.t))S.push(o)});S.sort((x,y)=>x.d<y.d?1:x.d>y.d?-1:0);console.log('GOV',g.kind,nm,L.length,'併入澎管處');return}
   out.src[key]={name:nm,cat:g.cat,kind:g.kind,items:L};console.log('GOV',g.kind,nm,L.length,L[0]?L[0].d+' '+L[0].t.slice(0,30):'')}
  catch(e){console.log('GOV讀不到',g.kind,nm,String(e).slice(0,140),e.cause?(e.cause.code||'')+' '+String(e.cause.message||'').slice(0,80):'');if(old.src&&old.src[key])out.src[key]=old.src[key]}});
 const same=JSON.stringify(out.src)===JSON.stringify(old.src||{});
 out.at=same&&old.at?old.at:new Date(Date.now()+8*3600e3).toISOString().slice(0,16).replace('T',' ');
 fs.mkdirSync('news',{recursive:true});fs.writeFileSync(OUT,JSON.stringify(out))})();
