/* MIT PhoneBox graphics: ringSvg and shaded chart algorithm adapted for offline ES5 WebViews. */
(function(){
"use strict";
var names={nexo:"NEXO CORE",mnemo:"MNEMO · NAS",logos:"LOGOS · IA",vision:"ALIEN VISION"};
var colors={nexo:"#2dd4bf",mnemo:"#a78bfa",logos:"#38bdf8",vision:"#fb923c"};
var fields=[["cpu_percent","CPU","#2dd4bf","%"],["ram_percent","RAM","#a78bfa","%"],["disk_percent","DISK","#84cc16","%"],["cpu_temp_c","TEMP","#fb923c","°C"]];
var ids=Object.keys(names),cards={},history={},selected="all",matrix=false,deck=document.getElementById("deck"),nav=document.getElementById("nav");
var pages=["all"].concat(ids,["energy"]),clock=null,rotation=60,nextPage=Date.now()+60000,gesture=null,swipeUntil=0;
var energyCards=[],energyHist={},energyDefs=[
 ["geral","GERAL",[["current","A","#40efa0",16],["watts","W","#fbbf24",3680]]],
 ["casa","CASA",[["current","A","#38bdf8",16],["watts","W","#fbbf24",3680]]],
 ["mara","CASA MARA",[["current","A","#a78bfa",16],["watts","W","#fbbf24",3680]]],
 ["anexos","ANEXOS",[["current","A","#2dd4bf",16],["watts","W","#fbbf24",3680]]],
 ["adega","ADEGA",[["current","A","#38bdf8",16],["watts","W","#fbbf24",3680]]],
 ["solar","SOLAR",[["current","A","#fbbf24",16],["watts","W","#fb923c",3680]]],
 ["edp","EDP",[["current","A","#38bdf8",16],["watts","W","#a78bfa",3680]]]
];
function energyNumber(v){return typeof v==="number"&&isFinite(v)?v.toLocaleString("pt-PT",{maximumFractionDigits:2}):"—";}
function getEnergy(data,k){var e=data.energy&&data.energy[k==="edp/current"?"edp/watts":k];if(!e||typeof e.value!=="number"||!isFinite(e.value))return null;if(k==="edp/current")return {value:Math.abs(e.value)/230,received:e.received,retained:e.retained,stale:e.stale,estimated:true};return e;}
function collectEnergy(data){energyDefs.forEach(function(d){d[2].forEach(function(m){var k=d[0]+"/"+m[0],e=getEnergy(data,k),h=energyHist[k]||(energyHist[k]={last:0,values:[]});if(!e){h.last=0;h.values=[];return;}if(!e.retained&&!e.stale&&e.received!==h.last){h.last=e.received;h.values.push(e.value);if(h.values.length>90)h.values.shift();}});});}
function renderEnergyMeter(m,data){var e=getEnergy(data,m.key),v=e?e.value:null,max=m.fixed;
 m.value.textContent=e?(e.estimated?"≈":"")+energyNumber(v):"—";if(e)m.value.appendChild(el("em","",m.unit));
 m.scale.textContent=e?(e.retained?"RETIDO":e.stale?"ANTIGO":m.unit==="A"?"CORRENTE":"POTÊNCIA"):"SEM DADOS";
 if(e&&e.estimated)m.scale.textContent="EST. 230 V"+(e.retained?" · RETIDO":e.stale?" · ANTIGO":"");
 if(m.compact)m.scale.textContent="0–16 A"+(e&&(e.stale||e.retained)?" · RETIDO":"");
 m.ring.style.opacity=e?(e.stale||e.retained?".45":"1"):"0";
 m.ring.setAttribute("stroke-dashoffset",String(2*Math.PI*42*(1-Math.max(0,Math.min(1,Math.abs(v||0)/max)))));
 m.value.style.color=e&&(e.stale||e.retained)?"#93a5b0":e&&Math.abs(v)>max?"#f87171":m.color;
}
function makeEnergyCard(def,compact){
 var a=el("section","node energy-card"+(compact?" general-tile":""));a.style.setProperty("--accent",def[0]==="solar"?"#fbbf24":def[0]==="edp"?"#a78bfa":"#40efa0");
 var head=el("div","nodehead");head.appendChild(el("strong","",compact?"ENERGIA":def[1]));a.appendChild(head);
 var group=el("div","gauges energy-gauges");
 (compact?def[2].slice(0,1):def[2]).forEach(function(m){var k=def[0]+"/"+m[0],wrap=el("div","meter"),dial=el("div","dial"),value=el("span","value","—"),scale=el("span","energy-scale");
 wrap.style.setProperty("--q",m[2]);dial.innerHTML=ringSvg(0);var ring=dial.querySelector(".fg");dial.appendChild(value);wrap.appendChild(dial);wrap.appendChild(scale);
 group.appendChild(wrap);energyCards.push({key:k,unit:m[1],color:m[2],fixed:m[3],value:value,scale:scale,ring:ring,compact:compact});});
 a.appendChild(group);deck.appendChild(a);if(compact)a.onclick=function(){select("energy");};
}
function refreshEnergy(data){collectEnergy(data);energyCards.forEach(function(m){renderEnergyMeter(m,data);});}
var visionFields=[["gpu_percent","GPU","#38bdf8","%",100],["coral_inference_ms","CORAL","#fb923c","ms",50],["ai_detection_fps","IA","#f472b6","fps",50]];
function nodeFields(id,detail){return id==="vision"?(detail?fields.slice(0,3).concat(visionFields):fields.slice(0,3)):(detail?fields:fields.slice(0,3));}
function ratio(f,s){var v=s[f[0]];return typeof v==="number"&&isFinite(v)?v*100/(f[4]||100):null;}
function pad(v){return (v<10?"0":"")+v;}
var sky={
 sunny:'<circle cx="24" cy="24" r="9"/><path d="M24 3v6m0 30v6M3 24h6m30 0h6M9 9l4 4m22 22 4 4M9 39l4-4M35 13l4-4"/>',
 "clear-night":'<path d="M32 6a18 18 0 1 0 10 29A18 18 0 0 1 32 6Z"/>',
 cloudy:'<path d="M12 33a9 9 0 1 1 2-17 13 13 0 0 1 24 6 6 6 0 1 1 0 12H12Z"/>',
 partlycloudy:'<circle cx="17" cy="16" r="9"/><path d="M17 2v3M3 16h3M7 6l3 3m17-3-3 3"/><path d="M13 38a8 8 0 1 1 2-15 12 12 0 0 1 22 5 5 5 0 1 1 0 10Z" fill="#19222c"/>',
 fog:'<path d="M7 14h34M3 24h42M9 34h30"/>',
 rainy:'<path d="M11 28a8 8 0 1 1 3-15 12 12 0 0 1 23 5 5 5 0 1 1 0 10H11Zm5 6-4 8m14-8-4 8m14-8-4 8"/>',
 lightning:'<path d="M11 25a8 8 0 1 1 3-15 12 12 0 0 1 23 5 5 5 0 1 1 0 10H11Zm15 3-8 9h8l-4 8 13-13h-9Z"/>',
 snowy:'<path d="M24 3v42M6 13l36 22M6 35l36-22M18 7l6 6 6-6M18 41l6-6 6 6"/>',
 windy:'<path d="M4 15h28a6 6 0 1 0-6-6M3 25h36a6 6 0 1 1-6 6M6 35h15"/>',
 exceptional:'<path d="M24 6 45 42H3Z M24 17v12m0 6v1"/>'
};
function weatherSvg(condition){var k=({pouring:"rainy",hail:"snowy","snowy-rainy":"snowy","lightning-rainy":"lightning","windy-variant":"windy"})[condition]||condition;return sky[k]?'<svg viewBox="0 0 48 48" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round">'+sky[k]+'</svg>':"";}
function makeClock(){
 var ct=el("section","node utility clock-tile"),hm=el("div","clock-hm"),date=el("div","clock-date"),wt=el("section","node utility weather-tile"),wi=el("span","weather-icon","—"),temp=el("span","weather-temp","—");
 ct.appendChild(hm);ct.appendChild(date);wt.appendChild(wi);wt.appendChild(temp);
 deck.appendChild(ct);deck.appendChild(wt);makeEnergyCard(energyDefs[0],true);clock={hm:hm,date:date,wi:wi,temp:temp,wt:wt};
}
function updateClock(data){
 if(!clock)return;
 var d=new Date(),days=["dom.","seg.","ter.","qua.","qui.","sex.","sáb."],months=["jan.","fev.","mar.","abr.","mai.","jun.","jul.","ago.","set.","out.","nov.","dez."];
 clock.hm.textContent=pad(d.getHours())+":"+pad(d.getMinutes());
 clock.date.textContent=days[d.getDay()]+", "+d.getDate()+" "+months[d.getMonth()];
 if(data){var w=data.weather,ok=w&&typeof w.temperature_c==="number"&&isFinite(w.temperature_c)&&weatherSvg(w.condition);
 if(ok){clock.wi.innerHTML=weatherSvg(w.condition);clock.wi.style.color=w.condition==="sunny"||w.condition==="partlycloudy"?"#fbbf24":w.condition==="rainy"||w.condition==="pouring"?"#38bdf8":"#b9d1e4";}else{clock.wi.textContent="—";clock.wi.style.color="#93a5b0";}
 clock.temp.textContent=ok?fmt(w.temperature_c).replace(".",",")+"°":"—";
 clock.wt.setAttribute("aria-label",ok?w.condition+" "+w.temperature_c+" graus Celsius":"Meteorologia indisponível");}
}
function rotationTick(){
 var n=60,paused=false;try{n=Number(window.Hive.rotationSeconds());paused=window.Hive.rotationPaused();}catch(e){}
 if(!isFinite(n)||n<0)n=0;
 if(n!==rotation){rotation=n;nextPage=Date.now()+rotation*1000;}
 if(paused||gesture){nextPage=Date.now()+rotation*1000;}
 else if(rotation>0&&Date.now()>=nextPage){select(pages[(pages.indexOf(selected)+1)%pages.length]);}
 updateClock();
 var b=document.getElementById("rotation");if(b)b.textContent=rotation?"AUTO "+Math.max(0,Math.ceil((nextPage-Date.now())/1000))+"s":"AUTO OFF";
}
function el(tag,cls,text){var a=document.createElement(tag);if(cls)a.className=cls;if(text!==undefined)a.textContent=text;return a;}
function ringSvg(pct){var r=42,c=2*Math.PI*r,off=c*(1-Math.max(0,Math.min(100,pct))/100);return '<svg viewBox="0 0 100 100"><circle class="bg" cx="50" cy="50" r="'+r+'"/><circle class="fg" cx="50" cy="50" r="'+r+'" stroke-dasharray="'+c.toFixed(1)+'" stroke-dashoffset="'+off.toFixed(1)+'"/></svg>';}
function chart(canvas,series){
 var w=canvas.clientWidth,h=canvas.clientHeight;if(!w||!h)return;var d=window.devicePixelRatio||1;w=Math.round(w*d);h=Math.round(h*d);
 if(canvas.width!==w||canvas.height!==h){canvas.width=w;canvas.height=h;}var g=canvas.getContext("2d");g.clearRect(0,0,w,h);
 g.strokeStyle="rgba(255,255,255,0.07)";g.lineWidth=1;for(var j=1;j<4;j++){g.beginPath();g.moveTo(0,h*j/4);g.lineTo(w,h*j/4);g.stroke();}
 function trace(a){var step=w/Math.max(1,a.length-1),x=0;g.beginPath();for(var i=0;i<a.length;i++){var y=h-(Math.max(0,Math.min(100,a[i]))/100)*(h-4*d);if(i===0)g.moveTo(x,y);else g.lineTo(x+i*step,y);}return x;}
 series.forEach(function(s){if(s.data.length<2)return;var x=trace(s.data);g.lineTo(w,h);g.lineTo(x,h);g.closePath();var z=g.createLinearGradient(0,0,0,h);z.addColorStop(0,s.color+"55");z.addColorStop(1,s.color+"00");g.fillStyle=z;g.fill();});
 g.lineWidth=1.6*d;g.lineJoin="round";series.forEach(function(s){if(s.data.length<2)return;trace(s.data);g.strokeStyle=s.color;g.stroke();});
}
function fmt(v){return typeof v==="number"&&isFinite(v)?String(Math.round(v*10)/10):"—";}
function measure(s,k,u){return fmt(s[k])==="—"?"—":fmt(s[k])+u;}
function makeCard(id,detail){
 var a=el("section","node"+(detail?" detail-node":"")+(id==="vision"?" vision-node":""));a.style.setProperty("--accent",colors[id]);
 var head=el("div","nodehead"),state=el("span","state","SEM DADOS");head.appendChild(el("strong","",names[id]));head.appendChild(state);a.appendChild(head);
 var gauges=el("div",detail?"gauges detail-metrics":"gauges"),meters=[];
 var metrics=nodeFields(id,detail);
 metrics.forEach(function(f){var m=el("div","meter"),dial=el("div","dial"),value=el("span","value","—");m.style.setProperty("--q",f[2]);dial.innerHTML=ringSvg(0);dial.appendChild(value);m.appendChild(dial);m.appendChild(el("span","label",f[1]));var plot=null;if(detail){m.className+=" metric-panel";plot=el("canvas","metric-history");m.appendChild(plot);m.appendChild(el("span","metric-caption",f[0]==="cpu_temp_c"?"0–100 °C":f[0]==="coral_inference_ms"?"INFERÊNCIA · 0–50 ms":f[0]==="ai_detection_fps"?"DETEÇÃO · 0–50 fps":f[0]==="gpu_percent"?"MAIOR CARGA · 0–100%":"0–100%"));}gauges.appendChild(m);meters.push({fg:dial.querySelector(".fg"),value:value,plot:plot});});
 a.appendChild(gauges);var bottom=el("div","node-bottom"),note=el("div","note"),temp=el("span","node-temp");bottom.appendChild(note);if(!detail&&id!=="vision")bottom.appendChild(temp);a.appendChild(bottom);var c=null,more=null;
 if(detail){more=el("div","detail-meta");a.appendChild(more);}
 deck.appendChild(a);cards[id]={state:state,meters:meters,note:note,canvas:c,more:more,metrics:metrics,temp:temp};
 if(!detail)a.onclick=function(){select(id);};
}
function select(id){selected=id;nextPage=Date.now()+rotation*1000;deck.textContent="";deck.className=id==="all"?"overview":id==="energy"?"energy-grid":"detail";cards={};energyCards=[];clock=null;
 if(id==="energy"){energyDefs.forEach(function(d){makeEnergyCard(d,false);});}
 else{if(id==="all")makeClock();(id==="all"?ids:[id]).forEach(function(n){makeCard(n,id!=="all");});}
 Array.prototype.forEach.call(nav.children,function(b){b.className=b.getAttribute("data-id")===id?"selected":"";});refresh();}
pages.forEach(function(id){var b=el("button","",id==="all"?"HIVE":id==="energy"?"ENERGIA":id.toUpperCase());b.setAttribute("data-id",id);b.onclick=function(){select(id);};nav.appendChild(b);});
// Horizontal single-finger gestures only. Normal card taps remain unchanged.
function swipeDirection(dx,dy,elapsed){return elapsed<=1200&&Math.abs(dx)>=Math.max(45,deck.clientWidth*.07)&&Math.abs(dx)>Math.abs(dy)*1.5?(dx<0?1:-1):0;}
deck.addEventListener("touchstart",function(e){if(e.touches.length!==1){gesture=null;return;}var t=e.touches[0];gesture={x:t.clientX,y:t.clientY,at:Date.now()};},{passive:true});
deck.addEventListener("touchcancel",function(){gesture=null;},{passive:true});
deck.addEventListener("touchend",function(e){var start=gesture;gesture=null;if(!start||e.touches.length||!e.changedTouches.length)return;var t=e.changedTouches[0],dir=swipeDirection(t.clientX-start.x,t.clientY-start.y,Date.now()-start.at);if(!dir)return;e.preventDefault();swipeUntil=Date.now()+450;select(pages[(pages.indexOf(selected)+dir+pages.length)%pages.length]);},{passive:false});
deck.addEventListener("click",function(e){if(Date.now()<swipeUntil){e.preventDefault();e.stopPropagation();}},true);
function refresh(){
 var data;try{data=JSON.parse(window.Hive.snapshot());}catch(e){return;}
 var co=document.getElementById("connection");co.textContent=({CONNECTED:"Connected",CONNECTING:"Connecting",NOT_CONFIGURED:"Configure",DISCONNECTED:"Offline",AUTH_ERROR:"Auth error",CONNECTION_ERROR:"Connection error"}[data.connection]||"Offline");co.style.color=data.connection==="CONNECTED"?"#40efa0":"#fbbf24";
 updateClock(data);refreshEnergy(data);
 ids.forEach(function(id){var row=data.nodes[id]||{},valid=row.status==="ONLINE",s=row.sample||{},hist=history[id]||(history[id]={ts:null,series:nodeFields(id,true).map(function(){return [];})});
 if(!valid){hist.ts=null;hist.series.forEach(function(a){a.length=0;});}else if(hist.ts!==s.ts){if(hist.ts!==null&&(s.ts<hist.ts||s.ts-hist.ts>90))hist.series.forEach(function(a){a.length=0;});hist.ts=s.ts;nodeFields(id,true).forEach(function(f,i){var a=hist.series[i],v=ratio(f,s);if(typeof v!=="number"){a.length=0;return;}a.push(v);if(a.length>90)a.shift();});}
 var card=cards[id];if(!card)return;card.state.textContent=({ONLINE:"ONLINE",OFFLINE:"OFFLINE",STALE:"DESATUALIZADO",NO_DATA:"SEM DADOS",WAITING:"A AGUARDAR MQTT",DENIED:"SEM PERMISSÃO MQTT",DISCONNECTED:"SEM LIGAÇÃO"}[row.status]||"SEM DADOS");card.state.style.color=valid?"#40efa0":row.status==="OFFLINE"?"#f87171":"#fbbf24";
 card.meters.forEach(function(m,i){var f=card.metrics[i],v=valid?s[f[0]]:undefined,pct=valid?ratio(f,s):null,ok=typeof v==="number"&&isFinite(v)&&typeof pct==="number"&&isFinite(pct);m.fg.style.opacity=ok?"1":"0";m.fg.setAttribute("stroke-dashoffset",String(2*Math.PI*42*(1-Math.max(0,Math.min(100,ok?pct:0))/100)));m.value.textContent=ok?fmt(v):"—";if(ok)m.value.appendChild(el("em","",f[3]));});
 card.note.textContent=valid?(id==="vision"?"GPU "+measure(s,"gpu_percent","%")+" · CORAL "+measure(s,"coral_inference_ms"," ms")+" · IA "+measure(s,"ai_detection_fps"," fps"):"RAM "+measure(s,"ram_used_gib"," GiB")+" / "+measure(s,"ram_total_gib"," GiB")+" · DISCO LIVRE "+measure(s,"disk_free_gib"," GiB")):row.status==="DENIED"?"Verifica ACL do broker":"A aguardar telemetria MQTT";
 if(id!=="vision"){var t=s.cpu_temp_c,okTemp=valid&&typeof t==="number"&&isFinite(t);card.temp.textContent=okTemp?"♨ "+fmt(t)+"°C":"♨ —";card.temp.style.color=!okTemp?"#93a5b0":t>=85?"#ef4444":t>=75?"#fb923c":t>=60?"#fbbf24":"#40efa0";}
 if(id==="vision"&&!valid){var d=data.vision_diag||{};card.note.textContent=(d.prefix||"frigate")+" · stats "+(d.stats_rx||0)+" / health "+(d.health_rx||0)+" / telemetry "+(d.telemetry_rx||0)+" / GPU "+(d.gpu_rx||0)+" · "+(row.status==="WAITING"?"primeira publicação (~60s)":(d.last_reason||"sem telemetria"));}
 if(card.more){
 card.meters.forEach(function(m,i){if(m.plot)chart(m.plot,[{data:hist.series[i],color:card.metrics[i][2]}]);});
 var uptime=typeof s.uptime_s==="number"?Math.floor(s.uptime_s/86400)+"d "+Math.floor(s.uptime_s%86400/3600)+"h":"—";
 var blocks=valid?(id==="vision"?[["DISCO GRAVAÇÕES",measure(s,"disk_total_gib"," GiB")],["LIVRE",measure(s,"disk_free_gib"," GiB")],["UPTIME",uptime],["GPU",typeof s.gpu_percent==="number"?"Telemetria ativa · "+(s.gpu_source||"stats"):({device_not_visible:"GPU não visível",no_readable_counters:"Contadores indisponíveis",disabled:"Recolha desativada",retry_cooldown:"A repetir recolha",tool_unavailable:"Coletor indisponível",device_selection_unavailable:"Dispositivo não selecionado",collector_unavailable:"Coletor indisponível"}[s.gpu_state]||"Sem telemetria")],["NEURAL",s.neural_state?String(s.neural_state).toUpperCase()+" · "+(s.neural_device||"—"):"Sem sessão recente"],["NEURAL FPS",measure(s,"neural_actual_fps"," fps")],["NEURAL P50 / P95",measure(s,"neural_steady_p50_ms"," ms")+" / "+measure(s,"neural_steady_p95_ms"," ms")],["CPU NEURAL",measure(s,"neural_worker_cpu_percent","%")],["RAM NEURAL",measure(s,"neural_rss_mib"," MiB")],["FRAMES / DESCARTADOS",measure(s,"neural_frames","")+" / "+measure(s,"neural_dropped","")],["RECONEXÕES",measure(s,"neural_reconnects","")]]:[["RAM USADA",measure(s,"ram_used_gib"," GiB")],["DISCO LIVRE",measure(s,"disk_free_gib"," GiB")],["SWAP",measure(s,"swap_percent","%")],["BATERIA",measure(s,"battery_percent","%")],["UPTIME",uptime],["FALHAS",measure(s,"failed_services","")]]):[["ESTADO","Sem amostra atual"]];
 card.more.textContent="";blocks.forEach(function(b){var cell=el("div","meta-cell");cell.appendChild(el("span","meta-label",b[0]));cell.appendChild(el("strong","meta-value",b[1]));card.more.appendChild(cell);});
 }
 });
}
document.getElementById("settings").onclick=function(){window.Hive.settings();};document.getElementById("theme").onclick=function(){matrix=!matrix;document.body.className=matrix?"matrix":"";this.textContent=matrix?"DEPTH":"MATRIX";try{localStorage.setItem("matrix",matrix?"1":"0");}catch(e){}};
try{if(localStorage.getItem("matrix")==="1")document.getElementById("theme").click();}catch(e){}
select("all");rotationTick();setInterval(function(){rotationTick();refresh();},1000);window.addEventListener("resize",refresh);
}());