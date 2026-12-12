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
    data class Settings(val host:String, val port:Int, val user:String, val password:String, val tls:Boolean, val visionPrefix:String = "frigate", val energyRoot:String = "homeassistant/energy", val energyOverrides:Map<String,String> = emptyMap())
    companion object {
        const val ENERGY_ROOT="homeassistant/energia/"
        const val DEFAULT_ENERGY_ROOT="homeassistant/energy"
        val energyPlaces=linkedMapOf("geral" to "geral","casa" to "casa","mara" to "cmara","anexos" to "anexos","adega" to "adega","solar" to "solar_total","edp" to "edp/watts")
        fun defaultEnergyTopic(root:String,place:String)=root+"/"+energyPlaces.getValue(place)
        fun migrateTopic(place:String,topic:String):String?=when{
            place=="edp"&&topic=="homeassistant/energy/edp_power" -> null
            place=="solar"&&topic=="homeassistant/solar_energy" -> null
            else -> topic
        }
        // Each exact subscription maps to a logical metric. An explicit override disables legacy fallback.
        fun energyTopics(s:Settings):Map<String,String>{
            val out=linkedMapOf<String,String>()
            for(place in energyPlaces.keys){
                val prefix=s.energyOverrides[place]?:defaultEnergyTopic(s.energyRoot,place)
                if(place=="edp"){out[prefix]="edp/watts";continue}
                out[prefix+"/current"]=place+"/current"
                out[prefix+"/watts"]=place+"/watts"
                if(place=="solar"){out[prefix+"/power"]=place+"/watts";out[prefix+"/potencia"]=place+"/watts"}
                if((place !in s.energyOverrides || prefix==defaultEnergyTopic(s.energyRoot,place)) && s.energyRoot==DEFAULT_ENERGY_ROOT){
                    val old=when(place){"anexos"->"lavandaria";"solar"->"solar_total";else->place}
                    if(place!="adega"){
                        out[ENERGY_ROOT+old+"/current"]=place+"/current"
                        if(place=="solar")out[ENERGY_ROOT+old+"/potencia"]=place+"/watts"
                    }
                }
            }
            return out
        }
        fun circuitValue(key:String,payload:String):Double?{
            if(payload.length>64)return null
            val v=payload.trim().toDoubleOrNull()?:return null
            val range=when{key=="edp/watts" -> -100000.0..100000.0;key.endsWith("/current")->0.0..250.0;key.endsWith("/watts")->0.0..100000.0;else->return null}
            return v.takeIf{it.isFinite()&&it in range}
        }
        fun preferEnergy(old:JSONObject?,incoming:JSONObject,now:Long):Boolean{
            if(old==null)return true
            val oldLive=!old.optBoolean("retained")&&now-old.optLong("received")<=300
            val newLive=!incoming.optBoolean("retained")
            if(oldLive!=newLive)return newLive
            val oldPrimary=old.optBoolean("primary")
            val newPrimary=incoming.optBoolean("primary")
            return !oldPrimary||newPrimary||now-old.optLong("received")>300
        }
        val energyFields=mapOf(
            "geral/current" to 250.0,"casa/current" to 250.0,"mara/current" to 250.0,"lavandaria/current" to 250.0,
            "solar_1/current" to 250.0,"solar_2/current" to 250.0,"solar_3/current" to 250.0,"solar_total/current" to 250.0,
            "solar_1/potencia" to 100000.0,"solar_2/potencia" to 100000.0,"solar_3/potencia" to 100000.0,"solar_total/potencia" to 100000.0,
            "wc_mara_energia/corrente" to 250.0,"wc_mara_energia/tensao" to 600.0,"wc_mara_energia/energia" to 1e9,"wc_mara_energia/rele" to 1.0)
        fun energyValue(topic:String,payload:String):Double?{
            if(!topic.startsWith(ENERGY_ROOT)||payload.length>64)return null
            val key=topic.removePrefix(ENERGY_ROOT)
            val max=energyFields[key]?:return null
            val n=payload.trim().toDoubleOrNull()?:return null
            return n.takeIf{it.isFinite()&&it>=0&&it<=max&&(key!="wc_mara_energia/rele"||it==0.0||it==1.0)}
        }
        const val WEATHER_TOPIC="NEXO/HIVE/weather"
        private val conditions=setOf("clear-night","cloudy","exceptional","fog","hail","lightning","lightning-rainy","partlycloudy","pouring","rainy","snowy","snowy-rainy","sunny","windy","windy-variant")
        fun weatherSample(data:JSONObject,now:Long):JSONObject? {
            if(data.optString("schema")!="nexo.hive.weather.v1")return null
            val ts=(data.opt("ts") as? Number)?.toDouble() ?: return null
            val temp=(data.opt("temperature_c") as? Number)?.toDouble() ?: return null
            val condition=data.optString("condition")
            if(!ts.isFinite()||ts<now-1200||ts>now+10||!temp.isFinite()||temp !in -90.0..65.0||condition !in conditions)return null
            return JSONObject().put("ts",ts).put("temperature_c",temp).put("condition",condition)
        }
        val nodes = listOf("nexo", "mnemo", "logos", "vision")
        val fields = mapOf("cpu_percent" to 100.0,"ram_percent" to 100.0,"disk_percent" to 100.0,
            "cpu_temp_c" to 150.0,"swap_percent" to 100.0,"data_percent" to 100.0,
            "ram_used_gib" to 1000000.0,"ram_total_gib" to 1000000.0,"disk_free_gib" to 1000000.0,
            "disk_total_gib" to 1000000.0,"data_free_gib" to 1000000.0,"uptime_s" to 1000000000.0,
            "battery_percent" to 100.0,"failed_services" to 100000.0,"load_1m" to 100000.0)
        // Existing Frigate/ALIEN VISION stats report storage in MiB, not bytes.
        fun visionSample(data:JSONObject, extended:Boolean, now:Long):JSONObject? {
            if(extended && data.optString("schema") !in setOf("nexo.alien_vision.health.v1","alien.vision.telemetry.v1","alien.vision.gpu.v1"))return null
            val service=data.optJSONObject("service")
            val ts=(if(extended)data.opt("sample_timestamp") else service?.opt("last_updated")) as? Number ?: return null
            val t=ts.toDouble()
            val interval=if(extended)data.optDouble("interval",60.0).takeIf{it.isFinite()&&it>0}?:60.0 else 60.0
            val ttl=(3*interval).coerceIn(180.0,900.0)
            if(!t.isFinite() || t<now-ttl || t>now+10)return null
            val system=if(extended)data.optJSONObject("system") else data.optJSONObject("cpu_usages")?.optJSONObject("frigate.full_system")
            val storage=if(extended)data.optJSONObject("storage") else service?.optJSONObject("storage")?.optJSONObject("/media/frigate/recordings")
            fun n(o:JSONObject?,k:String,max:Double=1e12):Double?{
                val v=o?.opt(k)
                val d=when(v){is Number->v.toDouble();is String->v.trim().removeSuffix("%").trim().toDoubleOrNull();else->null}
                return d?.takeIf{it.isFinite()&&it>=0&&it<=max}
            }
            val safe=JSONObject().put("ts",t).put("ttl",ttl).put("source",if(extended)"vision_health" else "vision_stats")
            fun put(k:String,v:Double?){if(v!=null)safe.put(k,v)}
            put("cpu_percent",n(system,if(extended)"cpu_percent" else "cpu",100.0))
            put("ram_percent",n(system,if(extended)"memory_percent" else "mem",100.0))
            val total=n(storage,"total");val used=n(storage,"used");val free=n(storage,"free")
            if(total!=null&&total>0&&used!=null&&used<=total)put("disk_percent",100*used/total)
            if(total!=null)put("disk_total_gib",total/1024)
            if(free!=null&&(total==null||free<=total))put("disk_free_gib",free/1024)
            put("uptime_s",n(if(extended)data else service,"uptime",1e9))
            // Raw Frigate GPU usage may be a numeric string suffixed with "%".
            // If multiple GPUs are reported, show the busiest one, not a sum.
            val gpu=if(extended)data.optJSONObject("gpu")?:data.optJSONObject("gpu_usages") else data.optJSONObject("gpu_usages")
            if(gpu!=null){
                var usage:Double?=null
                for(key in gpu.keys()){
                    val v=n(gpu.optJSONObject(key),"gpu_percent",100.0)?:n(gpu.optJSONObject(key),"gpu",100.0)?:continue
                    usage=maxOf(usage?:0.0,v)
                }
                put("gpu_percent",usage)
            }
            if(extended){
                put("gpu_percent",n(data,"gpu_percent",100.0))
                val gs=data.optJSONObject("gpu_status")
                val status=gs?.optString("state")
                if(status in listOf("available","not_sampled","disabled","device_not_visible","retry_cooldown","tool_unavailable","device_selection_unavailable","collector_unavailable","no_readable_counters")){
                    safe.put("gpu_state",status)
                    val src=gs?.optString("source")
                    if(src in listOf("drm_fdinfo","intel_gpu_top","native_stats"))safe.put("gpu_source",src)
                }
            }
            if(data.optString("schema")=="alien.vision.gpu.v1")safe.put("source","vision_gpu")
            val neural=data.optJSONObject("neural")
            val nt=n(neural,"sample_timestamp")
            if(nt!=null && nt>=now-120 && nt<=now+10){
                val m=neural?.optJSONObject("metrics")
                put("neural_sample_ts",nt)
                for((key,max) in mapOf("actual_fps" to 100.0,"frames" to 10000000.0,"received_frames" to 100000000.0,"dropped" to 100000000.0,"reconnects" to 100000.0,"initialization_ms" to 1000000.0,"first_inference_ms" to 1000000.0,"steady_p50_ms" to 1000000.0,"steady_p95_ms" to 1000000.0,"worker_cpu_percent" to 100000.0,"rss_mib" to 1000000.0,"available_ram_mib" to 1000000.0,"objects_count" to 100000.0,"tracks_count" to 100000.0))put("neural_"+key,n(m,key,max))
                val device=neural?.optString("device")
                if(device in listOf("CPU","GPU"))safe.put("neural_device",device)
                val status=neural?.optString("state")
                if(status in listOf("running","complete","cancelled","error"))safe.put("neural_state",status)
            }
            val detectors=data.optJSONObject("detectors")
            if(detectors!=null){
                val coral=detectors.optJSONObject("coral")
                put("coral_inference_ms",n(coral,"inference_speed",100000.0)?.takeIf{it>0})
            }
            // Detection throughput is FPS, not utilization. Health envelopes
            // omit the aggregate, but include per-camera detection_fps.
            val directFps=n(data,"detection_fps",100000.0)
            val cameraStats=data.optJSONObject("cameras")
            var sum=0.0;var known=0
            if(cameraStats!=null)for(key in cameraStats.keys()){
                val fps=n(cameraStats.optJSONObject(key),"detection_fps",100000.0)?:continue
                sum+=fps;known++
            }
            put("ai_detection_fps",directFps?:sum.takeIf{known>0&&it<=100000})
            // Do not mistake detector/Coral temperatures for CPU temperature.
            val cams=data.optJSONObject("cameras")
            if(cams!=null){
                var count=0;var online=0
                val keys=cams.keys()
                while(keys.hasNext()&&count<100){val cam=cams.optJSONObject(keys.next())?:continue;count++;if((n(cam,"camera_fps")?:0.0)>0)online++}
                safe.put("camera_count",count).put("camera_online",online)
            }
            if(listOf("cpu_percent","ram_percent","disk_percent","gpu_percent","gpu_state","coral_inference_ms","ai_detection_fps").none{safe.has(it)})return null
            return safe
        }
        // Keep independently fresh sources; an incomplete health packet must never erase stats.
        fun mergeVision(stats:JSONObject?,health:JSONObject?,now:Long,telemetry:JSONObject?=null,gpu:JSONObject?=null):JSONObject? {
            val fresh=listOfNotNull(stats,health,telemetry,gpu).filter {
                val t=it.optDouble("ts")
                t.isFinite() && t<=now+10 && t>=now-it.optDouble("ttl",180.0)
            }.sortedWith(compareBy<JSONObject>{it.optDouble("ts")}.thenBy{when(it.optString("source")){"vision_gpu"->2;"vision_stats"->1;else->0}})
            if(fresh.isEmpty())return null
            val out=JSONObject()
            for(src in fresh){
                if(src.has("gpu_state")&&!src.has("gpu_percent")){out.remove("gpu_percent");out.remove("gpu_source")}
                for(k in src.keys()){
                    if(k !in listOf("ts","ttl","source")&&!src.isNull(k))out.put(k,src.get(k))
                }
            }
            if(out.optDouble("neural_sample_ts",0.0)<now-120){val keys=out.keys().asSequence().filter{it.startsWith("neural_")}.toList();for(k in keys)out.remove(k)}
            val newest=fresh.last()
            out.put("ts",newest.getDouble("ts")).put("ttl",newest.optDouble("ttl",180.0))
            out.put("source",if(fresh.size==2 && telemetry==null && gpu==null)"stats+health" else if(fresh.size>1)"combined" else newest.optString("source"))
            return out
        }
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
    private val energy=mutableMapOf<String,JSONObject>()
    private var weather:JSONObject?=null
    private var visionStats:JSONObject?=null
    private var visionHealth:JSONObject?=null
    private var visionTelemetry:JSONObject?=null
    private var visionGpu:JSONObject?=null
    private var visionGpuRx=0L
    private var visionTelemetryRx=0L
    private var visionStatsRx=0L
    private var visionHealthRx=0L
    private var visionConnectedAt=0L
    private var visionRoot="frigate"
    private var broker=""
    private var visionGrants=""
    private var visionReceived=0L
    private var visionAccepted=0L
    private var visionRejected=0L
    private var visionLastTopic=""
    private var visionLastBytes=0
    private var visionLastReason=""
    private var visionLastReceived=0L
    private fun resetVision(s:Settings){
        weather=null;energy.clear()
        visionRoot=s.visionPrefix;broker=s.host+":"+s.port
        visionGrants="";visionReceived=0;visionAccepted=0;visionRejected=0
        visionStats=null;visionHealth=null;visionTelemetry=null;visionGpu=null;visionStatsRx=0;visionHealthRx=0;visionTelemetryRx=0;visionGpuRx=0;visionConnectedAt=0
        visionLastTopic="";visionLastBytes=0;visionLastReason="";visionLastReceived=0
    }
    private val samples=mutableMapOf<String,JSONObject>()
    private val availability=mutableMapOf<String,String>()
    private fun current(g:Long)=synchronized(lock){generation==g}
    private fun dispose(c:MqttClient?) {
        if(c==null)return
        runCatching { if(c.isConnected) c.disconnectForcibly(0,1000) }
        runCatching { c.close(true) }
    }
    fun start(s:Settings) {
        val g=synchronized(lock){generation++;state=if(s.host.isBlank()) "NOT_CONFIGURED" else "CONNECTING";samples.clear();availability.clear();resetVision(s);generation}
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
        synchronized(lock){if(generation!=g)return;state="CONNECTING";samples.clear();availability.clear();resetVision(s)}
        val energySubscriptions=energyTopics(s)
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
                    val metric=energySubscriptions[topic]
                    if(metric!=null){
                        if(message.payload.size>64)return
                        val raw=message.payload.toString(Charsets.UTF_8).trim()
                        val value=circuitValue(metric,raw)
                        synchronized(lock){
                            if(generation!=g)return
                            if(value==null){if(raw in listOf("null","unavailable","unknown")&&energy[metric]?.optString("topic")==topic)energy.remove(metric);return}
                            val now=System.currentTimeMillis()/1000
                            val entry=JSONObject().put("value",value).put("received",now).put("retained",message.isRetained).put("primary",!topic.startsWith(ENERGY_ROOT)||s.energyRoot=="homeassistant/energia"||s.energyOverrides.containsKey(metric.substringBefore('/'))).put("topic",topic)
                            if(preferEnergy(energy[metric],entry,now))energy[metric]=entry
                        }
                        return
                    }
                    if(topic==WEATHER_TOPIC){
                        if(message.payload.size>2048)return
                        synchronized(lock){
                            if(generation!=g)return
                            val sample=runCatching{weatherSample(JSONObject(message.payload.toString(Charsets.UTF_8)),System.currentTimeMillis()/1000)}.getOrNull()
                            if(sample!=null && (weather?.optDouble("ts")?:0.0)<=sample.optDouble("ts"))weather=sample
                        }
                        return
                    }
                    val visionRoot=s.visionPrefix
                    if(topic==visionRoot+"/alien/gpu" || topic==visionRoot+"/alien/telemetry" || topic==visionRoot+"/nexo/health" || topic==visionRoot+"/stats" || topic==visionRoot+"/available"){
                        synchronized(lock){
                            if(generation!=g)return
                            visionReceived++;visionLastTopic=topic;visionLastBytes=message.payload.size;visionLastReceived=System.currentTimeMillis()/1000
                            if(message.payload.size>262144){visionRejected++;visionLastReason="Mensagem demasiado grande";return}
                            val raw=message.payload.toString(Charsets.UTF_8)
                            if(topic.endsWith("/available")){
                                if(raw=="offline"||raw=="stopped"){availability["vision"]="offline";samples.remove("vision");visionStats=null;visionHealth=null;visionTelemetry=null;visionGpu=null}
                                else if(raw=="online")availability["vision"]="online"
                                visionLastReason="Disponibilidade: "+(availability["vision"]?:"desconhecida")
                            }else{
                                val obj=runCatching{JSONObject(raw)}.getOrNull()
                                if(obj==null){visionRejected++;visionLastReason="JSON inválido";return}
                                val now=System.currentTimeMillis()/1000
                                val telemetry=topic.endsWith("/alien/telemetry")
                                val gpu=topic.endsWith("/alien/gpu")
                                val extended=gpu||telemetry||topic.endsWith("/nexo/health")
                                if(gpu)visionGpuRx++ else if(telemetry)visionTelemetryRx++ else if(extended)visionHealthRx++ else visionStatsRx++
                                val v=runCatching{visionSample(obj,extended,now)}.getOrNull()
                                if(v==null){
                                    visionRejected++
                                    val stamp=if(extended)obj.optDouble("sample_timestamp") else obj.optJSONObject("service")?.optDouble("last_updated")?:Double.NaN
                                    visionLastReason=if(stamp.isFinite())"Amostra inválida; idade "+(now-stamp).toLong()+"s" else "Timestamp ausente"
                                    return
                                }
                                visionAccepted++;visionLastReason="Telemetria válida"
                                val previous=if(gpu)visionGpu else if(telemetry)visionTelemetry else if(extended)visionHealth else visionStats
                                if(previous==null||previous.optDouble("ts")<=v.optDouble("ts")){
                                    if(gpu)visionGpu=v else if(telemetry)visionTelemetry=v else if(extended)visionHealth=v else visionStats=v
                                }
                            }
                        }
                        return
                    }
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
            val topics=nodes.filter{it!="vision"}.flatMap{listOf("NEXO/HIVE/$it/telemetry","NEXO/HIVE/$it/availability")}.toTypedArray()
            val token=link.subscribeWithResponse(topics,IntArray(topics.size){1})
            if(token.grantedQos.any{it==128})throw IllegalStateException("HIVE subscription denied")
            // Existing Vision topics are optional: broker ACL denial must not disconnect the three HIVE nodes.
            val visionTopics=arrayOf(s.visionPrefix+"/nexo/health",s.visionPrefix+"/stats",s.visionPrefix+"/alien/telemetry",s.visionPrefix+"/alien/gpu",s.visionPrefix+"/available")
            val visionToken=link.subscribeWithResponse(visionTopics,IntArray(visionTopics.size){1})
            synchronized(lock){if(generation==g){
                visionGrants=visionToken.grantedQos.joinToString(",")
                visionConnectedAt=System.currentTimeMillis()/1000
                if(visionToken.grantedQos.take(4).all{it==128})availability["vision"]="denied"
            }}
            // Weather is optional; denied subscriptions must not interrupt node telemetry.
            runCatching{link.subscribeWithResponse(WEATHER_TOPIC,1)}
            // Exact read-only topics; no wildcard telemetry or publish/control capability.
            val et=energySubscriptions.keys.toTypedArray()
            runCatching{link.subscribeWithResponse(et,IntArray(et.size){1})}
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
            val sample=if(n=="vision")mergeVision(visionStats,visionHealth,now,visionTelemetry,visionGpu) else samples[n]
            val status=when{
                state!="CONNECTED" -> "DISCONNECTED"
                availability[n]=="offline" -> "OFFLINE"
                availability[n]=="denied" -> "DENIED"
                sample==null && n=="vision" && (visionStats!=null||visionHealth!=null||visionTelemetry!=null||visionGpu!=null) -> "STALE"
                sample==null && n=="vision" && visionConnectedAt>0 && now-visionConnectedAt<75 -> "WAITING"
                sample==null -> "NO_DATA"
                sample.optDouble("ts")<now-sample.optDouble("ttl",90.0) || sample.optDouble("ts")>now+10 -> "STALE"
                else -> "ONLINE"
            }
            val row=JSONObject().put("status",status)
            if(status=="ONLINE")row.put("sample",sample)
            out.put(n,row)
        }
        val e=JSONObject()
        if(state=="CONNECTED")for((k,v) in energy){
            val age=now-v.optLong("received")
            if(age>=0)e.put(k,JSONObject(v.toString()).put("stale",age>300L))
        }
        JSONObject().put("connection",state).put("nodes",out).put("energy",e).put("weather",if(state=="CONNECTED")weather?.takeIf{it.optDouble("ts")>=now-1200&&it.optDouble("ts")<=now+10}?:JSONObject.NULL else JSONObject.NULL).put("vision_diag",JSONObject()
            .put("broker",broker).put("prefix",visionRoot).put("suback",visionGrants)
            .put("received",visionReceived).put("accepted",visionAccepted).put("rejected",visionRejected)
            .put("stats_rx",visionStatsRx).put("health_rx",visionHealthRx).put("telemetry_rx",visionTelemetryRx).put("gpu_rx",visionGpuRx)
            .put("connected_seconds",if(visionConnectedAt>0)now-visionConnectedAt else 0)
            .put("last_topic",visionLastTopic).put("last_bytes",visionLastBytes).put("last_reason",visionLastReason)
            .put("last_age",if(visionLastReceived>0)now-visionLastReceived else JSONObject.NULL)).toString()
    }
}
