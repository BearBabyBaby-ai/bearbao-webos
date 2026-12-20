window.__ctrAudit=function(lim){lim=lim||3;
 function P(s){s=String(s||'');var m=s.match(/color\(srgb\s+([\d.]+)\s+([\d.]+)\s+([\d.]+)(?:\s*\/\s*([\d.]+))?\)/);if(m)return[+m[1]*255,+m[2]*255,+m[3]*255,m[4]!=null?+m[4]:1];m=s.match(/rgba?\(([^)]+)\)/);if(!m)return null;var p=m[1].split(/[ ,\/]+/).filter(Boolean).map(parseFloat);return[p[0],p[1],p[2],p.length>3?p[3]:1]}
 function L(c){var a=c.slice(0,3).map(function(v){v/=255;return v<=0.03928?v/12.92:Math.pow((v+0.055)/1.055,2.4)});return 0.2126*a[0]+0.7152*a[1]+0.0722*a[2]}
 function cr(a,b){var x=L(a),y=L(b);return(Math.max(x,y)+0.05)/(Math.min(x,y)+0.05)}
 function mix(base,top,a){return base.map(function(v,i){return v*(1-a)+top[i]*a})}
 function layer(e){var cs=getComputedStyle(e),b=P(cs.backgroundColor),gi=cs.backgroundImage;
  if(gi&&gi!=='none'){var g=gi.match(/color\(srgb[^)]+\)|rgba?\([^)]+\)/g);if(g&&g.length){var cs2=g.map(P).filter(Boolean),av=[0,1,2].map(function(i){return cs2.reduce(function(s,c){return s+c[i]},0)/cs2.length}),aa=cs2.reduce(function(s,c){return s+c[3]},0)/cs2.length;return[av[0],av[1],av[2],aa]}if(/url\(/.test(gi))return[252,247,236,0.9]}
  return b&&b[3]>0?b:null}
 function bgOf(el){var S=[],e=el;while(e&&e.nodeType===1){var l=layer(e);if(l)S.push(l);if(l&&l[3]>=0.98)break;e=e.parentElement}var c=[255,252,242];for(var i=S.length-1;i>=0;i--)c=mix(c,S[i],S[i][3]);return c}
 var out=[],n=0;
 document.querySelectorAll('body *').forEach(function(el){if(/^(SCRIPT|STYLE|CANVAS|SVG|IMG|OPTION|TEXTAREA|INPUT)$/.test(el.tagName)||el.closest('svg,.leaflet-container,canvas,.mxtmp'))return;
  var t='';el.childNodes.forEach(function(x){if(x.nodeType===3)t+=x.textContent});t=t.trim();if(!t)return;
  var r=el.getBoundingClientRect();if(r.width<2||r.height<2)return;var cs=getComputedStyle(el);if(cs.visibility==='hidden'||cs.display==='none'||+cs.opacity<0.2)return;
  var p=el;while(p){if(getComputedStyle(p).display==='none')return;p=p.parentElement}
  var col=P(cs.color);if(!col)return;var bg=bgOf(el);var c=mix(bg,col,col[3]);var k=cr(c,bg);n++;
  if(k<lim)out.push({t:t.slice(0,24),k:Math.round(k*100)/100,col:cs.color,bg:'rgb('+bg.map(Math.round).join(',')+')',cls:(el.tagName+'.'+String(el.className).split(' ').slice(0,3).join('.')),par:(el.parentElement?el.parentElement.tagName+'.'+String(el.parentElement.className).split(' ')[0]:'')})});
 return {n:n,bad:out.length,s:out.slice(0,40)}};
