/* MIT PhoneBox graphics: ringSvg and shaded chart algorithm adapted for offline ES5 WebViews. */
(function(){
"use strict";
var names={nexo:"NEXO CORE",mnemo:"MNEMO · NAS",logos:"LOGOS · IA",vision:"ALIEN VISION"};
var colors={nexo:"#2dd4bf",mnemo:"#a78bfa",logos:"#38bdf8",vision:"#fb923c"};
var fields=[["cpu_percent","CPU","#2dd4bf","%"],["ram_percent","RAM","#a78bfa","%"],["disk_percent","DISK","#84cc16","%"],["cpu_temp_c","TEMP","#fb923c","°C"]];
var ids=Object.keys(names),cards={},history={},selected="all",matrix=false,deck=document.getElementById("deck"),nav=document.getElementById("nav");
var pages=["all"].concat(ids),clock=null,rotation=60,nextPage=Date.now()+60000;
var cameraField=["camera_online","CÂMARAS","#fb923c",""];
function nodeFields(id,detail){return id==="vision"?(detail?fields.slice(0,3).concat([cameraField]):fields.slice(0,3)):(detail?fields:fields.slice(0,3));}
function ratio(f,s){var v=s[f[0]];return f[0]==="camera_online"?(typeof s.camera_count==="number"&&s.camera_count>0?v*100/s.camera_count:null):v;}
function pad(v){return (v<10?"0":"")+v;}
function makeClock(){
 var a=el("section","hive-clock"),line=el("div","clock-time"),hm=el("span","clock-hm"),ss=el("span","clock-ss"),date=el("div","clock-date"),status=el("div","clock-status"),rot=el("div","clock-rotation");
 line.appendChild(hm);line.appendChild(ss);a.appendChild(line);a.appendChild(date);a.appendChild(status);a.appendChild(rot);deck.appendChild(a);clock={hm:hm,ss:ss,date:date,status:status,rot:rot};
}
function updateClock(data){
 if(!clock)return;
 var d=new Date(),days=["domingo","segunda-feira","terça-feira","quarta-feira","quinta-feira","sexta-feira","sábado"],months=["janeiro","fevereiro","março","abril","maio","junho","julho","agosto","setembro","outubro","novembro","dezembro"];
 clock.hm.textContent=pad(d.getHours())+":"+pad(d.getMinutes());clock.ss.textContent=pad(d.getSeconds());
 clock.date.textContent=days[d.getDay()]+", "+d.getDate()+" de "+months[d.getMonth()];
 if(data){var active=ids.filter(function(id){return data.nodes[id]&&data.nodes[id].status==="ONLINE";}).length;clock.status.textContent=active+" / "+ids.length+" NÓS ONLINE";}
 clock.rot.textContent=rotation?"ROTAÇÃO · "+Math.max(0,Math.ceil((nextPage-Date.now())/1000))+" s":"ROTAÇÃO DESLIGADA";
}
function rotationTick(){
 var n=60,paused=false;try{n=Number(window.Hive.rotationSeconds());paused=window.Hive.rotationPaused();}catch(e){}
 if(!isFinite(n)||n<0)n=0;
 if(n!==rotation){rotation=n;nextPage=Date.now()+rotation*1000;}
 if(paused){nextPage=Date.now()+rotation*1000;}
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
 function trace(a){var step=w/89,x=w-(a.length-1)*step;g.beginPath();for(var i=0;i<a.length;i++){var y=h-(Math.max(0,Math.min(100,a[i]))/100)*(h-4*d);if(i===0)g.moveTo(x,y);else g.lineTo(x+i*step,y);}return x;}
 series.forEach(function(s){if(s.data.length<2)return;var x=trace(s.data);g.lineTo(w,h);g.lineTo(x,h);g.closePath();var z=g.createLinearGradient(0,0,0,h);z.addColorStop(0,s.color+"55");z.addColorStop(1,s.color+"00");g.fillStyle=z;g.fill();});
 g.lineWidth=1.6*d;g.lineJoin="round";series.forEach(function(s){if(s.data.length<2)return;trace(s.data);g.strokeStyle=s.color;g.stroke();});
}
function fmt(v){return typeof v==="number"&&isFinite(v)?String(Math.round(v*10)/10):"—";}
function measure(s,k,u){return fmt(s[k])==="—"?"—":fmt(s[k])+u;}
function makeCard(id,detail){
 var a=el("section","node");a.style.setProperty("--accent",colors[id]);
 var head=el("div","nodehead"),state=el("span","state","SEM DADOS");head.appendChild(el("strong","",names[id]));head.appendChild(state);a.appendChild(head);
 var gauges=el("div","gauges"),meters=[];
 var metrics=nodeFields(id,detail);
 metrics.forEach(function(f){var m=el("div","meter"),dial=el("div","dial"),value=el("span","value","—");m.style.setProperty("--q",f[2]);dial.innerHTML=ringSvg(0);dial.appendChild(value);m.appendChild(dial);m.appendChild(el("span","label",f[1]));gauges.appendChild(m);meters.push({fg:dial.querySelector(".fg"),value:value});});
 a.appendChild(gauges);var note=el("div","note");a.appendChild(note);var c=null,more=null;
 if(detail){a.appendChild(el("div","note",id==="vision"?"CPU · RAM · DISK · CÂMARAS (%)  |  histórico da sessão":"CPU · RAM · DISK · TEMP  |  histórico da sessão"));c=el("canvas","chart");a.appendChild(c);more=el("div","note");a.appendChild(more);}
 deck.appendChild(a);cards[id]={state:state,meters:meters,note:note,canvas:c,more:more,metrics:metrics};
 if(!detail)a.onclick=function(){select(id);};
}
function select(id){selected=id;nextPage=Date.now()+rotation*1000;deck.textContent="";deck.className=id==="all"?"overview":"detail";cards={};clock=null;if(id==="all")makeClock();(id==="all"?ids:[id]).forEach(function(n){makeCard(n,id!=="all");});Array.prototype.forEach.call(nav.children,function(b){b.className=b.getAttribute("data-id")===id?"selected":"";});refresh();}
["all"].concat(ids).forEach(function(id){var b=el("button","",id==="all"?"HIVE":id.toUpperCase());b.setAttribute("data-id",id);b.onclick=function(){select(id);};nav.appendChild(b);});
function refresh(){
 var data;try{data=JSON.parse(window.Hive.snapshot());}catch(e){return;}
 var co=document.getElementById("connection");co.textContent="MQTT · "+({CONNECTED:"LIGADO",CONNECTING:"A LIGAR",NOT_CONFIGURED:"CONFIGURAR",DISCONNECTED:"OFFLINE",AUTH_ERROR:"AUTENTICAÇÃO",CONNECTION_ERROR:"ERRO DE LIGAÇÃO"}[data.connection]||"OFFLINE");co.style.color=data.connection==="CONNECTED"?"#40efa0":"#fbbf24";
 updateClock(data);
 ids.forEach(function(id){var row=data.nodes[id]||{},valid=row.status==="ONLINE",s=row.sample||{},hist=history[id]||(history[id]={ts:null,series:[[],[],[],[]]});
 if(!valid){hist.ts=null;hist.series.forEach(function(a){a.length=0;});}else if(hist.ts!==s.ts){if(hist.ts!==null&&(s.ts<hist.ts||s.ts-hist.ts>90))hist.series.forEach(function(a){a.length=0;});hist.ts=s.ts;nodeFields(id,true).forEach(function(f,i){var a=hist.series[i],v=ratio(f,s);if(typeof v!=="number"){a.length=0;return;}a.push(v);if(a.length>90)a.shift();});}
 var card=cards[id];if(!card)return;card.state.textContent=({ONLINE:"ONLINE",OFFLINE:"OFFLINE",STALE:"DESATUALIZADO",NO_DATA:"SEM DADOS",WAITING:"A AGUARDAR MQTT",DENIED:"SEM PERMISSÃO MQTT",DISCONNECTED:"SEM LIGAÇÃO"}[row.status]||"SEM DADOS");card.state.style.color=valid?"#40efa0":row.status==="OFFLINE"?"#f87171":"#fbbf24";
 card.meters.forEach(function(m,i){var f=card.metrics[i],v=valid?s[f[0]]:undefined,pct=valid?ratio(f,s):null,ok=typeof v==="number"&&isFinite(v)&&typeof pct==="number"&&isFinite(pct);m.fg.style.opacity=ok?"1":"0";m.fg.setAttribute("stroke-dashoffset",String(2*Math.PI*42*(1-Math.max(0,Math.min(100,ok?pct:0))/100)));m.value.textContent=ok?fmt(v):"—";if(ok)m.value.appendChild(el("em","",f[0]==="camera_online"?"/"+fmt(s.camera_count):f[3]));});
 card.note.textContent=valid?(id==="vision"?"GRAVAÇÕES LIVRES "+measure(s,"disk_free_gib"," GiB")+" · CÂMARAS "+measure(s,"camera_online","")+"/"+measure(s,"camera_count",""):"RAM "+measure(s,"ram_used_gib"," GiB")+" / "+measure(s,"ram_total_gib"," GiB")+" · DISCO LIVRE "+measure(s,"disk_free_gib"," GiB")):row.status==="DENIED"?"Verifica ACL do broker":"A aguardar telemetria MQTT";
 if(id==="vision"&&!valid){var d=data.vision_diag||{};card.note.textContent=(d.prefix||"frigate")+" · stats "+(d.stats_rx||0)+" / health "+(d.health_rx||0)+" · "+(row.status==="WAITING"?"primeira publicação (~60s)":(d.last_reason||"sem telemetria"));}
 if(card.canvas){chart(card.canvas,nodeFields(id,true).map(function(f,i){return {data:hist.series[i],color:f[2]};}));card.more.textContent=valid?(id==="vision"?"DISCO GRAVAÇÕES "+measure(s,"disk_total_gib"," GiB")+" · UPTIME "+(typeof s.uptime_s==="number"?Math.floor(s.uptime_s/86400)+"d "+Math.floor(s.uptime_s%86400/3600)+"h":"—"):"SWAP "+measure(s,"swap_percent","%")+" · DADOS "+measure(s,"data_free_gib"," GiB livres")+" · BATERIA "+measure(s,"battery_percent","%")+" · UPTIME "+(typeof s.uptime_s==="number"?Math.floor(s.uptime_s/86400)+"d "+Math.floor(s.uptime_s%86400/3600)+"h":"—")+" · FALHAS "+measure(s,"failed_services","")):"Sem amostra atual";if(id==="vision"){var diag=data.vision_diag||{};card.more.textContent+=" · MQTT "+(diag.broker||"")+" / "+(diag.prefix||"")+" · STATS "+(diag.stats_rx||0)+" / HEALTH "+(diag.health_rx||0)+" · RX "+(diag.received||0)+" / OK "+(diag.accepted||0)+" / ERRO "+(diag.rejected||0)+" · SUB "+(diag.suback||"—")+" · "+(diag.last_topic||"A aguardar publicação")+(diag.last_reason?" · "+diag.last_reason:"");}}
 });
}
document.getElementById("settings").onclick=function(){window.Hive.settings();};document.getElementById("theme").onclick=function(){matrix=!matrix;document.body.className=matrix?"matrix":"";this.textContent=matrix?"DEPTH":"MATRIX";try{localStorage.setItem("matrix",matrix?"1":"0");}catch(e){}};
try{if(localStorage.getItem("matrix")==="1")document.getElementById("theme").click();}catch(e){}
select("all");rotationTick();setInterval(function(){rotationTick();refresh();},1000);window.addEventListener("resize",refresh);
}());