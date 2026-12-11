package net.oxog.phonebox.deskpanel

import org.json.JSONObject
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID
import java.util.Locale
import java.text.SimpleDateFormat
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory

/** Read-only MQTT; exact subscriptions, no publish API. */
internal class FailSaveMonitorFeed {
    data class Settings(val host:String,val port:Int,val user:String,val password:String,val tls:Boolean,val topic:String)
    companion object {
        const val TTL=120L
        fun timestamp(o:JSONObject):Long? {
            val value=o.optString("timestamp")
            if(!value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(Z|[+-][0-9]{2}:[0-9]{2})")))return null
            val normalized=if(value.endsWith("Z"))value.dropLast(1)+"+0000" else value.dropLast(3)+value.takeLast(2)
            return runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US).apply{isLenient=false}.parse(normalized)?.time?.div(1000) }.getOrNull()
        }
        fun valid(raw:String,schema:String,now:Long):JSONObject? {
            val o=runCatching{JSONObject(raw)}.getOrNull()?:return null
            if(o.optString("schema")!=schema)return null
            val ts=timestamp(o)?:return null
            if(ts>now+10)return null
            if(schema=="failsave-mqtt-v1" && (now-ts>TTL || o.opt("online")!=true))return null
            return o
        }
        fun alarmState(sample:JSONObject?,event:JSONObject?,now:Long):JSONObject? {
            val ts=sample?.let{timestamp(it)}?:0L
            val at=event?.let{timestamp(it)}?:0L
            // Retained events older than a fresh heartbeat are historical only.
            val selected=if(event!=null && at>=ts && at>=now-TTL && at<=now+10)event else sample?.optJSONObject("alerts")
            val state=selected?.optString("state")
            return if(state=="active" || state=="clear" || state=="unknown")selected else null
        }
    }
    private val lock=Any()
    private val worker=Executors.newSingleThreadScheduledExecutor()
    private var generation=0L
    private var client:MqttClient?=null
    private var state="NOT_CONFIGURED"
    private var available="unknown"
    private var telemetry:JSONObject?=null
    private var alarm:JSONObject?=null
    private var received=0L
    private var rejected=0L
    private var lastTopic=""
    private var error=""
    private fun current(g:Long)=synchronized(lock){generation==g}
    private fun dispose(c:MqttClient?){ if(c!=null){runCatching{if(c.isConnected)c.disconnectForcibly(0,1000)};runCatching{c.close(true)}} }
    private fun reset(){available="unknown";telemetry=null;alarm=null;received=0;rejected=0;lastTopic="";error=""}
    fun start(s:Settings){
        val g=synchronized(lock){generation++;reset();state=if(s.host.isBlank()||s.topic.isBlank())"NOT_CONFIGURED" else "CONNECTING";generation}
        worker.execute{dispose(client);client=null;if(s.host.isNotBlank()&&s.topic.isNotBlank()&&current(g))connect(s,g,2)}
    }
    fun stop(){synchronized(lock){generation++;state="DISCONNECTED";reset()};worker.execute{dispose(client);client=null}}
    fun close(){stop();worker.shutdown()}
    private fun retry(s:Settings,g:Long,delay:Int){if(current(g))runCatching{worker.schedule({if(current(g))connect(s,g,(delay*2).coerceAtMost(60))},delay.toLong(),TimeUnit.SECONDS)}}
    private fun connect(s:Settings,g:Long,delay:Int){
        if(!current(g))return
        dispose(client);client=null
        synchronized(lock){if(generation!=g)return;reset();state="CONNECTING"}
        var c:MqttClient?=null
        try{
            val link=MqttClient((if(s.tls)"ssl://" else "tcp://")+s.host+":"+s.port,"fs-monitor-"+UUID.randomUUID().toString().take(12),MemoryPersistence())
            c=link;client=link
            link.setCallback(object:MqttCallback{
                override fun connectionLost(cause:Throwable?){
                    synchronized(lock){if(generation!=g)return;state="DISCONNECTED";reset();error="Ligação perdida"}
                    retry(s,g,delay)
                }
                override fun deliveryComplete(token:IMqttDeliveryToken?){}
                override fun messageArrived(topic:String,message:MqttMessage){
                    synchronized(lock){
                        if(generation!=g)return
                        received++;lastTopic=topic
                        if(message.payload.size>65536){rejected++;return}
                        val raw=message.payload.toString(Charsets.UTF_8)
                        if(topic==s.topic+"/availability"){
                            if(raw=="online"||raw=="offline")available=raw else rejected++
                            if(raw=="offline"){telemetry=null;alarm=null}
                            return
                        }
                        val schema=when(topic){s.topic->"failsave-mqtt-v1";s.topic+"/alarm"->"failsave-alarm-v1";else->return}
                        val o=valid(raw,schema,System.currentTimeMillis()/1000)
                        if(o==null){rejected++;return}
                        val prior=if(topic==s.topic)telemetry else alarm
                        if(prior!=null && (timestamp(prior)?:0)>(timestamp(o)?:0))return
                        if(topic==s.topic)telemetry=o else alarm=o
                    }
                }
            })
            val options=MqttConnectOptions().apply{
                isCleanSession=true;isAutomaticReconnect=false;connectionTimeout=8;keepAliveInterval=30
                mqttVersion=MqttConnectOptions.MQTT_VERSION_3_1_1
                if(s.user.isNotEmpty()){userName=s.user;password=s.password.toCharArray()}
                if(s.tls){socketFactory=SSLSocketFactory.getDefault();isHttpsHostnameVerificationEnabled=true}
            }
            link.connect(options)
            if(!current(g)){dispose(link);client=null;return}
            val topics=arrayOf(s.topic,s.topic+"/availability",s.topic+"/alarm")
            val token=link.subscribeWithResponse(topics,intArrayOf(1,1,1))
            if(token.grantedQos.any{it==128})throw IllegalStateException("ACL recusou subscrição")
            synchronized(lock){if(generation==g&&link.isConnected)state="CONNECTED"}
        }catch(e:Exception){
            dispose(c);client=null
            synchronized(lock){if(generation!=g)return;state=if(e is MqttException&&(e.reasonCode==4||e.reasonCode==5))"AUTH_ERROR" else "CONNECTION_ERROR";reset();error=if(e is IllegalStateException)"ACL: subscrição recusada" else "Verificar rede, broker e credenciais"}
            retry(s,g,delay)
        }
    }
    fun snapshot():String=synchronized(lock){
        val now=System.currentTimeMillis()/1000
        val ts=telemetry?.let{timestamp(it)}
        val status=when{
            state!="CONNECTED"->state
            available=="offline"->"OFFLINE"
            ts==null->"NO_DATA"
            ts<now-TTL||ts>now+10->"STALE"
            available!="online"->"NO_AVAILABILITY"
            else->"ONLINE"
        }
        val fresh=if(status=="ONLINE")telemetry else null
        val currentAlarm=if(state=="CONNECTED"&&available=="online")alarmState(fresh,alarm,now) else null
        JSONObject().put("connection",state).put("status",status).put("availability",available)
            .put("sample",fresh?:JSONObject.NULL).put("alerts",currentAlarm?:JSONObject.NULL)
            .put("last_event",alarm?:JSONObject.NULL).put("age",if(ts!=null)now-ts else JSONObject.NULL)
            .put("received",received).put("rejected",rejected).put("last_topic",lastTopic).put("error",error).toString()
    }
}
