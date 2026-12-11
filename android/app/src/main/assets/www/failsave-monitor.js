(function(){
'use strict';
var page=0, lastRotate=Date.now(), cards=document.getElementById('cards');
function el(tag,cls,text){var n=document.createElement(tag);if(cls)n.className=cls;if(text!==undefined)n.textContent=String(text);return n;}
function num(v,unit,digits){return typeof v==='number'&&isFinite(v)?v.toFixed(digits===undefined?1:digits)+' '+unit:'—';}
function text(v){return typeof v==='string'&&v?v:'—';}
function pct(v){return num(v,'%',0);}
function duration(v){return typeof v==='number'&&isFinite(v)&&v>=0?Math.floor(v/3600)+'h '+Math.floor(v%3600/60)+'m':'—';}
function card(title,value,lines,bar){var c=el('article','card');c.appendChild(el('h2','',title));c.appendChild(el('div','metric',value));(lines||[]).forEach(function(v){c.appendChild(el('div','sub',v));});if(typeof bar==='number'&&isFinite(bar)){var b=el('div','bar'),i=el('i');i.style.width=Math.max(0,Math.min(100,bar))+'%';b.appendChild(i);c.appendChild(b);}cards.appendChild(c);}
function read(){try{return JSON.parse(FailSave.snapshot());}catch(e){return {};}}
function ups(title,u,rasp){u=u||{};var ok=u.available===true,v=ok?(rasp?u.battery_percent_estimated:u.battery_percent):null;card(title,pct(v),ok?(rasp?['Bateria estimada','Tensão: '+num(u.voltage_v,'V'),'Corrente: '+num(u.current_ma,'mA'),'Potência: '+num(u.power_w,'W')]:['Carga: '+pct(u.load_percent),'Autonomia: '+duration(u.runtime_seconds),'Tensão: '+num(u.voltage_v,'V')]):['Sem leitura disponível'],v);}
var labels={ONLINE:'Telemetria online',OFFLINE:'FAILSAVE OFFLINE',STALE:'DADOS DESATUALIZADOS',NO_DATA:'A aguardar telemetria',NO_AVAILABILITY:'JSON atual · sem availability',NOT_CONFIGURED:'Configurar broker MQTT',CONNECTING:'A ligar ao MQTT',AUTH_ERROR:'Autenticação recusada',CONNECTION_ERROR:'Erro de ligação MQTT',DISCONNECTED:'MQTT desligado'};
function render(){var s=read(),d=s.sample||{},a=s.alerts||{},m=d.mains_230v||{},env=d.datacenter_environment||{},r=d.raspberry||{},g=d.gsm||{};
var active=a.state==='active',clear=a.state==='clear'&&a.active===false,online=s.status==='ONLINE',healthy=online&&clear&&d.alerts&&d.alerts.engine_active===true;
var status=active?'ALARME ATIVO':healthy?'ALARMES LIMPOS · ONLINE':online?'Estado dos alarmes não confirmado':labels[s.status]||'Sem ligação';
var b=document.getElementById('banner');b.className='banner '+(active||s.status==='OFFLINE'?'bad':healthy?'good':'warn');document.getElementById('status').textContent=status;document.getElementById('detail').textContent=active?text((a.current||a).title):labels[s.status]||'';
document.getElementById('clock').textContent=new Date().toLocaleTimeString('pt-PT',{hour12:false});document.getElementById('site').textContent=d.site||'FAILSAVE MONITOR';document.getElementById('age').textContent=typeof s.age==='number'?'Última amostra: '+Math.max(0,s.age)+' s':'Sem dados';
var seconds=0;try{seconds=FailSave.rotationSeconds();if(page!==4&&seconds>=10&&!FailSave.rotationPaused()&&Date.now()-lastRotate>=seconds*1000){page=(page+1)%4;lastRotate=Date.now();}}catch(e){}
Array.prototype.forEach.call(document.querySelectorAll('nav button'),function(n){n.className=Number(n.getAttribute('data-page'))===page?'selected':'';});
cards.textContent='';
if(page===0||page===1){var states={ok:'NORMAL',failure:'FALHA',disabled:'DESATIVADA',unknown:'DESCONHECIDA'};card('Rede 230 V',states[m.state]||'—',['Microcorte: '+num(m.last_microcut_seconds,'s')]);ups('UPS DataCenter',d.ups_datacenter,false);ups('UPS Sala IT',d.ups_sala_it,false);ups('UPS Raspberry',d.ups_raspberry,true);}
if(page===0||page===2){card('Ambiente DataCenter',env.available===true?num(env.temperature_c,'°C'):'—',['Humidade: '+(env.available===true?pct(env.humidity_percent):'—')]);card('Raspberry Pi',num(r.cpu_temp_c,'°C'),['CPU: '+pct(r.cpu_percent),'Uptime: '+duration(r.uptime_seconds)],r.cpu_percent);card('GSM / 4G',pct(g.signal_percent),['Tecnologia: '+text(g.technology),'IPv4: '+(g.ipv4===true?'Sim':g.ipv4===false?'Não':'—')],g.signal_percent);card('Motor de alarmes',d.alerts&&d.alerts.engine_active===true?'ATIVO':d.alerts&&d.alerts.engine_active===false?'INATIVO':'—',[]);}
if(page===3){card('Alarmes',active?(typeof a.count==='number'?String(a.count):'ATIVO'):clear?'0':'—',[active?'Incidentes ativos':clear?'Recuperação confirmada':'Estado não confirmado']);(Array.isArray(a.items)?a.items:[]).slice(0,30).forEach(function(i){card(text(i.severity),text(i.title),[text(i.source)]);});if(s.last_event)card('Último evento (histórico)',text(s.last_event.title),[text(s.last_event.timestamp)]);}
if(page===4){
var n=s.network||{},ack=s.subacks||{};
function grant(v){return v===128?'RECUSADO':typeof v==='number'?'QoS '+v:'—';}
function time(v){return typeof v==='number'&&v>0?new Date(v*1000).toLocaleTimeString('pt-PT'):'—';}
var controls=el('section','diag-actions');[['Testar ping + porta',function(){FailSave.testNetwork();}],['Reconectar MQTT',function(){FailSave.reconnect();}],['Ver / copiar JSON',function(){FailSave.showJson();}]].forEach(function(pair){var b=el('button','',pair[0]);b.onclick=function(){try{pair[1]();}catch(e){}};controls.appendChild(b);});cards.appendChild(controls);
card('Servidor configurado',text(s.broker),['Tópico: '+text(s.base_topic)]);
card('Ping ICMP',n.running?'A testar…':text(n.ping),['Um ping bloqueado não significa porta MQTT bloqueada']);
card('Porta TCP',n.running?'A testar…':text(n.tcp),[typeof n.tcp_ms==='number'?'Tempo: '+n.tcp_ms+' ms':text(n.tcp_error),'IP local: '+text(n.local_ip),'IP remoto: '+text(n.remote_ip)]);
card('MQTT / autenticação',s.connack?'CONNACK OK':labels[s.connection]||s.connection||'—',[text(s.error)]);
card('SUBACK principal',grant(ack.base),['Availability: '+grant(ack.availability),'Alarm: '+grant(ack.alarm)]);
card('JSON no tópico principal',String(s.base_received||0),['Aceites: '+(s.base_accepted||0),text(s.base_result),'Recebido: '+time(s.base_at),'Bytes: '+(s.base_bytes||0)+' · Retained: '+(s.base_retained?'sim':'não')]);
card('Disponibilidade',text(s.availability),['Última mensagem: '+time(s.availability_at),'Último alarme: '+time(s.alarm_at)]);
card('Todas as mensagens',String(s.received||0),['Rejeitadas: '+(s.rejected||0),'Último tópico: '+text(s.last_topic)]);
if(n.ping_output){var box=el('article','card diag-wide');box.appendChild(el('h2','','Resultado ping'));box.appendChild(el('pre','ping-output',n.ping_output));cards.appendChild(box);}
}
}
document.getElementById('settings').onclick=function(){try{FailSave.settings();}catch(e){}};Array.prototype.forEach.call(document.querySelectorAll('nav button'),function(n){n.onclick=function(){page=Number(n.getAttribute('data-page'));lastRotate=Date.now();render();};});render();setInterval(render,1000);
})();