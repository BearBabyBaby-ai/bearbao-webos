/* 每小時由 GitHub 自動執行：讀中央氣象署鄉鎮預報網頁（馬公、湖西、白沙、西嶼、望安、七美），
   產出 wx/cwa.json 給天氣頁讀。解析方式與雲端程式 WebOS雲端搜尋.gs 的 cwa、cwaweek 相同（不用金鑰）。 */
const fs=require('fs');
const PAGES={};
function cwaGet_(url){return PAGES[url.replace(/\?T=\d+$/,'')]||''}
function cwaOfficialTown_(){return null}
function cwaShortApi_(){return []}
const CacheService={getScriptCache:()=>({get:()=>null,put:()=>{}})};
const PropertiesService={getScriptProperties:()=>({getProperty:()=>null})};
function cwaCells_(tr) {
  var out = [], re = /<t[hd]([^>]*)>([\s\S]*?)<\/t[hd]>/gi, m;
  while ((m = re.exec(tr))) { var sp = /colspan\s*=\s*["']?(\d+)/i.exec(m[1]); out.push({ h: m[2], t: m[2].replace(/<br\s*\/?>/gi, ' ').replace(/<[^>]+>/g, ' ').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&ge;/g, '≥').replace(/&le;/g, '≤').replace(/&amp;/g, '&').replace(/&nbsp;/g, ' ').replace(/\s+/g, ' ').trim(), n: sp ? +sp[1] : 1 }); }
  return out;
}
function cwaRows_(html) {
  var rows = [], re = /<tr[\s\S]*?<\/tr>/gi, m;
  while ((m = re.exec(html))) { var c = cwaCells_(m[0]); if (!c.length) continue; var lab = c[0].t, v = []; c.slice(1).forEach(function (x) { for (var i = 0; i < x.n; i++) v.push(x); }); rows.push({ lab: lab, v: v }); }
  return rows;
}
function cwaYear_(md) { var n = new Date(), y = n.getFullYear(), mo = +md.split('/')[0]; if (mo < n.getMonth() + 1 - 6) y++; else if (mo > n.getMonth() + 1 + 6) y--; return y + '/' + ('0' + mo).slice(-2) + '/' + ('0' + md.split('/')[1]).slice(-2); }
function cwaVal_(obj,field,key){
 var g=obj[field];if(!g||!Object.prototype.hasOwnProperty.call(g,key))return '';var v=g[key];return v==null?'':String(v).trim()
}
function cwaNumber_(v){return /^-?\d+(?:\.\d+)?$/.test(v)?Number(v):null}
function cwaPct_(v){var n=cwaNumber_(String(v).replace(/%$/,''));return n!==null&&n>=0&&n<=100?n:null}
function cwaBf_(o){var v=cwaVal_(o,'風速','BeaufortScale');return v||cwaVal_(o,'風速','WindScale')}
function cwaGe_(v){return String(v==null?'':v).replace(/^>=\s*/,'≥').replace(/\s+/g,'').trim()}
function cwaWalk_(town,fn){
  var by={};(town&&town.WeatherElement||[]).forEach(function(e){(e.Time||[]).forEach(function(t){
    var k=String(t.StartTime||t.DataTime||'').slice(0,16);if(!/^\d{4}-\d\d-\d\dT\d\d:\d\d$/.test(k)||!t.ElementValue||!t.ElementValue[0])return;
    if(!by[k])by[k]={};by[k][e.ElementName]=t.ElementValue[0]
  })});
  return Object.keys(by).sort().map(function(k){return fn(k.slice(0,10).replace(/-/g,'/'),k.slice(11),by[k])}).filter(Boolean)
}
function cwaWeek_(p){
  var tid=String(p.tid||'');if(!/^100160[1-6]$/.test(tid))return {ok:false,err:'地點不對'};
  var cache=CacheService.getScriptCache(),ck='cwaw48_'+tid,hit=cache.get(ck);if(hit)return JSON.parse(hit);
  var town=cwaOfficialTown_('F-D0047-047',tid);
  var w=town?cwaWalk_(town,function(d,t,o){
    var n=function(field,key){return cwaNumber_(cwaVal_(o,field,key))};
    var praw=cwaVal_(o,'12小時降雨機率','ProbabilityOfPrecipitation');
    var vals={d:d,t:t,hi:n('最高溫度','MaxTemperature'),lo:n('最低溫度','MinTemperature'),ahi:n('最高體感溫度','MaxApparentTemperature'),alo:n('最低體感溫度','MinApparentTemperature'),
      p:cwaPct_(praw),pd:praw==='-'?1:0,bf:cwaGe_(cwaBf_(o)),ws:cwaGe_(cwaVal_(o,'風速','WindSpeed'))};
    return vals.hi!==null||vals.lo!==null||vals.ahi!==null||vals.alo!==null?vals:null
  }):[];
  /* API 缺欄（體感／降雨／風級／風速任一）或整份讀不到時，用氣象署一週網頁逐欄補齊，不整份二選一 */
  var need=!w.length||w.some(function(x){return x.ahi===null||x.alo===null||(x.p===null&&!x.pd)||!x.bf||!x.ws});
  if(need){
    var page=cwaWeekPage_(tid),by={};
    page.forEach(function(x){by[x.d+' '+x.t]=x});
    if(!w.length)w=page;
    else w.forEach(function(x){var y=by[x.d+' '+x.t];if(!y)return;
      ['hi','lo','ahi','alo','p','pd','bf','ws','wd','wx','rh'].forEach(function(k){if(x[k]===null||x[k]===''||x[k]===undefined)x[k]=y[k]})});
  }
  var out={ok:true,w:w};if(w.length)try{cache.put(ck,JSON.stringify(out),900)}catch(e){}
  return out
}
function cwaWeekPage_(tid){
  var html=cwaGet_('https://www.cwa.gov.tw/V8/C/W/Town/MOD/Week/'+tid+'_Week_PC.html?T='+Date.now());if(!html)return [];
  var txt=function(h){return h?String(h).replace(/<[^>]+>/g,' ').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&ge;/g,'≥').replace(/&nbsp;/g,' ').replace(/\s+/g,' ').trim():''};
  var num=function(h){var x=h&&/tem-C[^>]*>\s*(-?\d+(?:\.\d+)?)/.exec(h);if(!x){var t=txt(h),m=/^(-?\d+(?:\.\d+)?)/.exec(t);x=m?[0,m[1]]:null}return x?+x[1]:null};
  var days={},re=/<th[^>]*id="PC7_D(\d)"[^>]*>[\s\S]*?(\d{1,2}\/\d{1,2})/g,m;while((m=re.exec(html)))days[m[1]]=cwaYear_(m[2]);
  var cell=function(id){var o={},r=new RegExp('<td[^>]*headers="[^"]*PC7_'+id+'[^"]*PC7_D(\\d)[^"]*PC7_D\\d([DN])[^"]*"[^>]*>([\\s\\S]*?)</td>','g'),mm;while((mm=r.exec(html)))o[mm[1]+mm[2]]=mm[3];return o};
  var HI=cell('MaxT'),LO=cell('MinT'),AH=cell('MaxAT'),AL=cell('MinAT'),PO=cell('Po'),BF=cell('BF'),MS=cell('MS'),WD=cell('WD'),WX=cell('Wx'),RH=cell('RH'),out=[];
  Object.keys(days).sort().forEach(function(i){['D','N'].forEach(function(h){var k=i+h;if(HI[k]==null&&LO[k]==null)return;
    var pt=txt(PO[k]),pn=/(\d+)/.exec(pt),w=WX[k]&&/title="([^"]+)"/.exec(WX[k]);
    out.push({d:days[i],t:h=='D'?'06:00':'18:00',hi:num(HI[k]),lo:num(LO[k]),ahi:num(AH[k]),alo:num(AL[k]),p:pn?+pn[1]:null,pd:pt==='-'?1:0,bf:cwaGe_(txt(BF[k])),ws:cwaGe_(txt(MS[k])),wd:txt(WD[k]),wx:w?w[1]:'',rh:txt(RH[k])})})});
  if(out.length&&out.every(function(x){return x.ahi!==null&&x.alo!==null}))return out;
  /* 列標籤備援：每列 14 格（7 天 × 白天／晚上），日期列 colspan 展開後同樣 14 格 */
  var rows=cwaRows_(html),get=function(k){for(var i=0;i<rows.length;i++)if(rows[i].lab.indexOf(k)==0)return rows[i].v;return[]};
  var D=get('日期'),TM=get('時間'),rHI=get('最高溫'),rLO=get('最低溫'),rAH=get('體感最高溫'),rAL=get('體感最低溫'),rPO=get('降雨機率'),rBF=get('蒲福風級'),rMS=get('風速'),rWD=get('風向'),rRH=get('相對溼度');
  if(!rRH.length)rRH=get('相對濕度');
  var dates=[];D.forEach(function(c){var dd=/(\d{1,2}\/\d{1,2})/.exec(c.t);if(dd){var y=cwaYear_(dd[1]);if(dates[dates.length-1]!==y)dates.push(y)}});
  if(dates.length<7&&Object.keys(days).length)dates=Object.keys(days).sort().map(function(i){return days[i]});
  var out2=[];
  for(var j=0;j<14;j++){
    var di=Math.floor(j/2);if(!dates[di])continue;
    var hi=num(rHI[j]&&rHI[j].h),lo=num(rLO[j]&&rLO[j].h);if(hi===null&&lo===null)continue;
    var pt2=rPO[j]?rPO[j].t:'',pn2=/(\d+)/.exec(pt2);
    out2.push({d:dates[di],t:j%2?'18:00':'06:00',hi:hi,lo:lo,ahi:num(rAH[j]&&rAH[j].h),alo:num(rAL[j]&&rAL[j].h),
      p:pn2?+pn2[1]:null,pd:pt2==='-'?1:0,bf:cwaGe_(rBF[j]?rBF[j].t:''),ws:cwaGe_(rMS[j]?rMS[j].t:''),wd:rWD[j]?rWD[j].t:'',wx:'',rh:rRH[j]?rRH[j].t:''});
  }
  return out2.length>out.length?out2:out
}
function cwa_(p) {
  var tid = String(p.tid || ''); if (!/^10016\d\d$/.test(tid)) return { ok: false, err: '地點不對' };
  var cache = CacheService.getScriptCache(), ck = 'cwa_' + tid, hit = cache.get(ck); if (hit) return JSON.parse(hit);
  var H = cwaShortApi_(tid), C = [], T = String(Date.now());
  if(!H.length)try {
    var rows = cwaRows_(cwaGet_('https://www.cwa.gov.tw/V8/C/W/Town/MOD/3hr/' + tid + '_3hr_PC.html?T=' + T)), get = function (k) { for (var i = 0; i < rows.length; i++) if (rows[i].lab.indexOf(k) == 0) return rows[i].v; return []; };
    var D = get('日期'), Tm = get('時間'), Tp = get('溫度'), At = get('體感溫度'), Rh = get('相對溼度'), Wx = get('天氣狀況'), Pp = get('降雨機率'), Bf = get('蒲福風級'), Ws = get('風速'), Wd = get('風向');
    var c1 = function (x) { var m = x && /tem-C[^>]*>\s*(-?[\d.]+)/.exec(x.h); return m ? +m[1] : null; };
    var day = '', prev = '';
    for (var i = 0; i < Tm.length; i++) {
      var tm = (/(\d{1,2}:\d{2})/.exec(Tm[i].t) || [])[1]; if (!tm) continue; tm = ('0' + tm).slice(-5);
      var dd = D[i] && /(\d{1,2}\/\d{1,2})/.exec(D[i].t); if (dd && D.length >= Tm.length) day = cwaYear_(dd[1]);
      else if (!day) { var f = D[0] && /(\d{1,2}\/\d{1,2})/.exec(D[0].t); day = f ? cwaYear_(f[1]) : ''; }
      else if (prev && tm < prev) { var d0 = new Date(day.replace(/\//g, '-') + 'T00:00:00'); d0.setDate(d0.getDate() + 1); day = d0.getFullYear() + '/' + ('0' + (d0.getMonth() + 1)).slice(-2) + '/' + ('0' + d0.getDate()).slice(-2); }
      prev = tm;
      var wt = Wx[i] && /title="([^"]+)"/.exec(Wx[i].h);
      H.push({ d: day, t: tm, temp: c1(Tp[i]), at: c1(At[i]), rh: Rh[i] ? Rh[i].t : '', wx: wt ? wt[1] : '', pop: Pp[i] ? Pp[i].t : '', bf: Bf[i] ? Bf[i].t : '', ws: Ws[i] ? Ws[i].t : '', wd: Wd[i] ? Wd[i].t : '' });
    }
  } catch (x) {}
  try {
    var cr = cwaRows_(cwaGet_('https://www.cwa.gov.tw/V8/C/W/Town/MOD/Coastal/' + tid + 'C01_Coastal_PC.html?T=' + T)), cg = function (k) { for (var i = 0; i < cr.length; i++) if (cr[i].lab.indexOf(k) == 0) return cr[i].v; return []; };
    var CT = cg('時間'), CB = cg('風級'), CW = cg('風速'), CD = cg('風向'), CS = cg('流速'), CC = cg('流向'), WH = cg('浪高'), WR = cg('浪向'), PE = cg('週期');
    var ms = function (x, k) { var m = x && new RegExp(k + '_MS[^>]*>\\s*([^<]+)').exec(x.h); return m ? m[1].trim() : ''; }, kt = function (x, k) { var m = x && new RegExp(k + '_KS[^>]*>\\s*([^<]+)').exec(x.h); return m ? m[1].replace('&lt;', '<').trim() : ''; };
    for (var j = 0; j < CT.length; j++) {
      var m = /(\d{1,2}:\d{2})\s+(\d{1,2}\/\d{1,2})/.exec(CT[j].t); if (!m) continue;
      C.push({ d: cwaYear_(m[2]), t: ('0' + m[1]).slice(-5), bf: CB[j] ? CB[j].t : '', ws: ms(CW[j], 'WS'), wd: CD[j] ? CD[j].t : '', cs: ms(CS[j], 'CS'), ck: kt(CS[j], 'CS'), cd: CC[j] ? CC[j].t : '', wh: WH[j] ? WH[j].t : '', wr: WR[j] ? WR[j].t : '', per: PE[j] ? PE[j].t : '' });
    }
  } catch (x) {}
  var out = { ok: true, h: H, c: C };
  if (H.length || C.length) { try { cache.put(ck, JSON.stringify(out), 1800); } catch (x) {} }
  return out;
}
const TIDS=['1001601','1001602','1001603','1001604','1001605','1001606'];
async function load(u){for(let i=0;i<4;i++){try{const r=await fetch(u,{headers:{'User-Agent':'Mozilla/5.0'}});if(r.ok){const t=await r.text();if(t.length>1000)return t}}catch(e){}await new Promise(r=>setTimeout(r,3000))}return ''}
(async()=>{
  const base='https://www.cwa.gov.tw/V8/C/W/Town/MOD/';
  for(const t of TIDS)for(const u of [base+'Week/'+t+'_Week_PC.html',base+'3hr/'+t+'_3hr_PC.html',base+'Coastal/'+t+'C01_Coastal_PC.html'])PAGES[u]=await load(u);
  let old={};try{old=JSON.parse(fs.readFileSync('wx/cwa.json','utf8'))}catch(e){}
  const out={};
  for(const t of TIDS){
    const a=cwa_({tid:t}),w=cwaWeek_({tid:t}),o=old[t]||{};
    /* 這次讀不到的部分保留上一次的，不讓畫面整欄變空 */
    out[t]={h:a.h&&a.h.length?a.h:(o.h||[]),c:a.c&&a.c.length?a.c:(o.c||[]),w:w.w&&w.w.length?w.w:(o.w||[])};
    console.log(t,'逐3小時',out[t].h.length,'沿海',out[t].c.length,'一週',out[t].w.length);
  }
  fs.mkdirSync('wx',{recursive:true});fs.writeFileSync('wx/cwa.json',JSON.stringify(out));
})();
