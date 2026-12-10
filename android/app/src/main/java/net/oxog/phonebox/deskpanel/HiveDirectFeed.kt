package net.oxog.phonebox.deskpanel

import org.json.JSONObject
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory

/** Only fixed HIVE telemetry and availability subscriptions. No publish API. */
internal class HiveDirectFeed {
    data class Settings(val host:String, val port:Int, val user:String, val password:String, val tls:Boolean)
    companion object {
        val nodes = listOf("nexo", "mnemo", "logos", "vision")
        val fields = mapOf("cpu_percent" to 100.0,"ram_percent" to 100.0,"disk_percent" to 100.0,
            "cpu_temp_c" to 150.0,"swap_percent" to 100.0,"data_percent" to 100.0,
            "ram_used_gib" to 1000000.0,"ram_total_gib" to 1000000.0,"disk_free_gib" to 1000000.0,
            "disk_total_gib" to 1000000.0,"data_free_gib" to 1000000.0,"uptime_s" to 1000000000.0,
            "battery_percent" to 100.0,"failed_services" to 100000.0,"load_1m" to 100000.0)
        fun validate(node:String, data:JSONObject, now:Long):JSONObject? {
            if(node !in nodes || data.optString("schema")!="nexo.hive.telemetry.v1" || data.optString("node")!=node) return null
            val ts=(data.opt("ts") as? Number)?.toDouble() ?: return null
            if(!ts.isFinite() || ts<now-90 || ts>now+10) return null
            val safe=JSONObject().put("ts",ts)
            for((key,max) in fields) {
                val n=(data.opt(key) as? Number)?.toDouble()
                if(n!=null && n.isFinite() && n>= (if(key=="cpu_temp_c") -40.0 else 0.0) && n<=max) safe.put(key,n)
            }
            if(listOf("cpu_percent","ram_percent","disk_percent","cpu_temp_c").none{safe.has(it)})return null
            return safe
        }
    }
    private val lock=Any()
    private val worker=Executors.newSingleThreadScheduledExecutor()
    private var generation=0L
    private var client:MqttClient?=null
    private var state="NOT_CONFIGURED"
    private val samples=mutableMapOf<String,JSONObject>()
    private val availability=mutableMapOf<String,String>()
    private fun current(g:Long)=synchronized(lock){generation==g}
    private fun dispose(c:MqttClient?) {
        if(c==null)return
        runCatching { if(c.isConnected) c.disconnectForcibly(0,1000) }
        runCatching { c.close(true) }
    }
    fun start(s:Settings) {
        val g=synchronized(lock){generation++;state=if(s.host.isBlank()) "NOT_CONFIGURED" else "CONNECTING";samples.clear();availability.clear();generation}
        worker.execute {
            dispose(client);client=null
            if(s.host.isNotBlank() && current(g)) connect(s,g,2)
        }
    }
    fun stop(){
        synchronized(lock){generation++;state="DISCONNECTED";samples.clear();availability.clear()}
        worker.execute{dispose(client);client=null}
    }
    fun close(){stop();worker.shutdown()}
    private fun retry(s:Settings,g:Long,delay:Int){
        if(!current(g))return
        runCatching { worker.schedule({if(current(g)) connect(s,g,(delay*2).coerceAtMost(60))},delay.toLong(),TimeUnit.SECONDS) }
    }
    private fun connect(s:Settings,g:Long,delay:Int){
        if(!current(g))return
        dispose(client);client=null
        synchronized(lock){if(generation!=g)return;state="CONNECTING";samples.clear();availability.clear()}
        var c:MqttClient?=null
        try{
            val uri=(if(s.tls)"ssl://" else "tcp://")+s.host+":"+s.port
            val link=MqttClient(uri,"hive-direct-"+UUID.randomUUID().toString().take(12),MemoryPersistence())
            c=link
            client=link
            link.setCallback(object:MqttCallback{
                override fun connectionLost(cause:Throwable?){
                    synchronized(lock){if(generation!=g)return;state="DISCONNECTED";samples.clear();availability.clear()}
                    retry(s,g,delay)
                }
                override fun deliveryComplete(token:IMqttDeliveryToken?){}
                override fun messageArrived(topic:String,message:MqttMessage){
                    if(message.payload.size>8192)return
                    val parts=topic.split("/")
                    if(parts.size!=4 || parts[0]!="NEXO" || parts[1]!="HIVE" || parts[2] !in nodes)return
                    val node=parts[2]
                    val value=message.payload.toString(Charsets.UTF_8)
                    synchronized(lock){
                        if(generation!=g)return
                        if(parts[3]=="availability"){
                            if(value=="online" || value=="offline"){
                                availability[node]=value
                                if(value=="offline")samples.remove(node)
                            }
                        }else if(parts[3]=="telemetry"){
                            val safe=runCatching{validate(node,JSONObject(value),System.currentTimeMillis()/1000)}.getOrNull() ?: return
                            if((samples[node]?.optDouble("ts") ?: 0.0)<=safe.optDouble("ts"))samples[node]=safe
                        }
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
            val topics=nodes.flatMap{listOf("NEXO/HIVE/$it/telemetry","NEXO/HIVE/$it/availability")}.toTypedArray()
            val token=link.subscribeWithResponse(topics,IntArray(topics.size){1})
            if(token.grantedQos.any{it==128})throw IllegalStateException("Subscription denied")
            synchronized(lock){if(generation==g && link.isConnected)state="CONNECTED"}
        }catch(e:Exception){
            dispose(c);client=null
            synchronized(lock){if(generation!=g)return;state=if(e is MqttException && (e.reasonCode==4 || e.reasonCode==5))"AUTH_ERROR" else "CONNECTION_ERROR";samples.clear();availability.clear()}
            retry(s,g,delay)
        }
    }
    fun snapshot():String=synchronized(lock){
        val now=System.currentTimeMillis()/1000
        val out=JSONObject()
        for(n in nodes){
            val sample=samples[n]
            val status=when{
                state!="CONNECTED" -> "DISCONNECTED"
                availability[n]=="offline" -> "OFFLINE"
                sample==null -> "NO_DATA"
                sample.optDouble("ts")<now-90 || sample.optDouble("ts")>now+10 -> "STALE"
                else -> "ONLINE"
            }
            val row=JSONObject().put("status",status)
            if(status=="ONLINE")row.put("sample",sample)
            out.put(n,row)
        }
        JSONObject().put("connection",state).put("nodes",out).toString()
    }
}
