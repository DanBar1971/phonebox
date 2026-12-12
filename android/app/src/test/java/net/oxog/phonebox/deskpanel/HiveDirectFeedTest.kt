package net.oxog.phonebox.deskpanel
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
class HiveDirectFeedTest {
    private fun sample()=JSONObject().put("schema","nexo.hive.telemetry.v1").put("node","nexo").put("ts",1000).put("cpu_percent",0).put("ram_percent",37)
    @Test fun acceptsValidZeroAndRejectsOld(){assertEquals(0.0,HiveDirectFeed.validate("nexo",sample(),1000)!!.getDouble("cpu_percent"),0.0);assertNull(HiveDirectFeed.validate("nexo",sample(),1091))}
    @Test fun rejectsWrongNodeAndFuture(){assertNull(HiveDirectFeed.validate("logos",sample(),1000));assertNull(HiveDirectFeed.validate("nexo",sample(),989))}
    @Test fun omitsInvalidAndPrivateFields(){val safe=HiveDirectFeed.validate("nexo",sample().put("disk_percent",999).put("secret","no").put("cpu_percent","4"),1000)!!;assertFalse(safe.has("disk_percent"));assertFalse(safe.has("secret"));assertFalse(safe.has("cpu_percent"))}
    @Test fun existingVisionHealth(){
        val d=JSONObject("""{"schema":"nexo.alien_vision.health.v1","sample_timestamp":1000,"interval":60,"system":{"cpu_percent":17,"memory_percent":28},"storage":{"total":2048,"used":512,"free":1536},"cameras":{"a":{"camera_fps":5},"b":{"camera_fps":0}}}""")
        val v=HiveDirectFeed.visionSample(d,true,1100)!!
        assertEquals(17.0,v.getDouble("cpu_percent"),0.0)
        assertEquals(25.0,v.getDouble("disk_percent"),0.0)
        assertEquals(1.5,v.getDouble("disk_free_gib"),0.0)
        assertEquals(1,v.getInt("camera_online"))
        assertFalse(v.has("cpu_temp_c"))
        assertNull(HiveDirectFeed.visionSample(d,true,1181))
    }
    @Test fun existingVisionStats(){
        val d=JSONObject("""{"service":{"last_updated":1000,"storage":{"/media/frigate/recordings":{"total":1024,"used":512,"free":512}}},"cpu_usages":{"frigate.full_system":{"cpu":"2.5","mem":"31.2"}}}""")
        val v=HiveDirectFeed.visionSample(d,false,1000)!!
        assertEquals(2.5,v.getDouble("cpu_percent"),0.0)
        assertEquals(31.2,v.getDouble("ram_percent"),0.0)
        assertEquals(50.0,v.getDouble("disk_percent"),0.0)
    }
    @Test fun liveDellStatsFixture(){
        val d=JSONObject("""{"service":{"uptime":12799,"last_updated":1796919478,"storage":{"/media/frigate/recordings":{"total":119614.6,"used":31403.2,"free":82090.3}}},"cpu_usages":{"frigate.full_system":{"cpu":"42.3","mem":"59.4"}}}""")
        val v=HiveDirectFeed.visionSample(d,false,1796919479)!!
        assertEquals(42.3,v.getDouble("cpu_percent"),0.0)
        assertEquals(59.4,v.getDouble("ram_percent"),0.0)
        assertEquals(26.25,v.getDouble("disk_percent"),0.02)
        assertEquals(80.1663,v.getDouble("disk_free_gib"),0.001)
    }
    private fun stats(t:Long)=JSONObject("""{"service":{"last_updated":$t,"storage":{"/media/frigate/recordings":{"total":119614.6,"used":31403.2,"free":82090.3}}},"cpu_usages":{"frigate.full_system":{"cpu":"42.3","mem":"59.4"}}}""")
    private fun health(t:Long)=JSONObject("""{"schema":"nexo.alien_vision.health.v1","sample_timestamp":$t,"interval":60,"system":{"cpu_percent":null,"memory_percent":null},"storage":{"total":119614.6,"used":31403.2,"free":82090.3},"cameras":{"a":{"camera_fps":5}}}""")
    @Test fun incompleteHealthNeverErasesFreshStats(){
        val st=HiveDirectFeed.visionSample(stats(1000),false,1000)
        val he=HiveDirectFeed.visionSample(health(1001),true,1001)
        val merged=HiveDirectFeed.mergeVision(st,he,1001)!!
        assertEquals(42.3,merged.getDouble("cpu_percent"),0.0)
        assertEquals(59.4,merged.getDouble("ram_percent"),0.0)
        assertEquals(1,merged.getInt("camera_online"))
        assertFalse(HiveDirectFeed.mergeVision(st,he,1181)!!.has("cpu_percent"))
        assertNull(HiveDirectFeed.mergeVision(st,he,1182))
    }
    @Test fun brokerReceivesBothTopicsWithoutLosingCpu(){
        val port=System.getenv("HIVE_TEST_BROKER") ?: return
        val feed=HiveDirectFeed()
        val pub=org.eclipse.paho.client.mqttv3.MqttClient("tcp://127.0.0.1:$port","hive-test-publisher",org.eclipse.paho.client.mqttv3.persist.MemoryPersistence())
        fun await(predicate:()->Boolean){
            val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12)
            while(System.nanoTime()<deadline){if(predicate())return;Thread.sleep(50)}
            fail("MQTT condition not reached: "+feed.snapshot())
        }
        fun snap()=JSONObject(feed.snapshot())
        fun sample()=snap().getJSONObject("nodes").getJSONObject("vision").optJSONObject("sample")
        try{
            pub.connect()
            feed.start(HiveDirectFeed.Settings("127.0.0.1",port.toInt(),"","",false,"frigate"))
            await{snap().getString("connection")=="CONNECTED"}
            val t=System.currentTimeMillis()/1000
            pub.publish("frigate/available","online".toByteArray(),1,false)
            pub.publish("frigate/stats",stats(t).toString().toByteArray(),1,false)
            await{sample()?.has("cpu_percent")==true}
            pub.publish("frigate/nexo/health",health(t).toString().toByteArray(),1,false)
            await{snap().getJSONObject("vision_diag").getLong("health_rx")==1L}
            assertEquals(42.3,sample()!!.getDouble("cpu_percent"),0.0)
            assertEquals(59.4,sample()!!.getDouble("ram_percent"),0.0)
            assertEquals(1,sample()!!.getInt("camera_online"))
            pub.publish("frigate/available","stopped".toByteArray(),1,false)
            await{snap().getJSONObject("nodes").getJSONObject("vision").getString("status")=="OFFLINE"}
            assertNull(sample())
        }finally{feed.close();if(pub.isConnected)pub.disconnect();pub.close()}
    }
    @Test fun weatherValidation(){
        val d=JSONObject().put("schema","nexo.hive.weather.v1").put("ts",1000).put("temperature_c",-3.5).put("condition","sunny").put("private","no")
        val w=HiveDirectFeed.weatherSample(d,1000)!!
        assertEquals(-3.5,w.getDouble("temperature_c"),0.0)
        assertFalse(w.has("private"))
        assertNull(HiveDirectFeed.weatherSample(d,2201))
        assertNull(HiveDirectFeed.weatherSample(d,989))
        assertNull(HiveDirectFeed.weatherSample(d.put("condition","invalid"),1000))
    }
    @Test fun retainedWeatherDeliveredOnConnect(){
        val port=System.getenv("HIVE_TEST_BROKER") ?: return
        val feed=HiveDirectFeed()
        val pub=org.eclipse.paho.client.mqttv3.MqttClient("tcp://127.0.0.1:$port","hive-weather-test",org.eclipse.paho.client.mqttv3.persist.MemoryPersistence())
        try{
            pub.connect()
            val d=JSONObject().put("schema","nexo.hive.weather.v1").put("ts",System.currentTimeMillis()/1000).put("temperature_c",3.5).put("condition","sunny")
            pub.publish(HiveDirectFeed.WEATHER_TOPIC,d.toString().toByteArray(),1,true)
            feed.start(HiveDirectFeed.Settings("127.0.0.1",port.toInt(),"","",false))
            val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12)
            var w:JSONObject?=null
            while(System.nanoTime()<deadline){w=JSONObject(feed.snapshot()).optJSONObject("weather");if(w!=null)break;Thread.sleep(50)}
            assertNotNull(w)
            assertEquals(3.5,w!!.getDouble("temperature_c"),0.0)
        }finally{feed.close();if(pub.isConnected){pub.publish(HiveDirectFeed.WEATHER_TOPIC,ByteArray(0),1,true);pub.disconnect()};pub.close()}
    }
    @Test fun validatesEnergyTopicsAndValues(){
        val root=HiveDirectFeed.ENERGY_ROOT
        assertEquals(4.97,HiveDirectFeed.energyValue(root+"geral/current","4.97")!!,0.0)
        assertEquals(18.5,HiveDirectFeed.energyValue(root+"geral/current","18.5")!!,0.0)
        assertEquals(26.6,HiveDirectFeed.energyValue(root+"solar_2/potencia","26.6")!!,0.0)
        assertNull(HiveDirectFeed.energyValue(root+"geral/current","NaN"))
        assertNull(HiveDirectFeed.energyValue(root+"geral/current","-1"))
        assertNull(HiveDirectFeed.energyValue(root+"unknown/current","1"))
        assertNull(HiveDirectFeed.energyValue(root+"wc_mara_energia/rele","0.5"))
    }
    @Test fun energyRetainAndLiveSamples(){
        val port=System.getenv("HIVE_TEST_BROKER") ?: return
        val feed=HiveDirectFeed()
        val pub=org.eclipse.paho.client.mqttv3.MqttClient("tcp://127.0.0.1:$port","hive-energy-test",org.eclipse.paho.client.mqttv3.persist.MemoryPersistence())
        val topic=HiveDirectFeed.ENERGY_ROOT+"geral/current"
        fun sample()=JSONObject(feed.snapshot()).getJSONObject("energy").optJSONObject("geral/current")
        fun await(predicate:()->Boolean){val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12);while(System.nanoTime()<deadline){if(predicate())return;Thread.sleep(50)};fail("Energy sample missing: "+feed.snapshot())}
        try{
            pub.connect();pub.publish(topic,"4.97".toByteArray(),1,true)
            feed.start(HiveDirectFeed.Settings("127.0.0.1",port.toInt(),"","",false))
            await{sample()!=null}
            assertEquals(4.97,sample()!!.getDouble("value"),0.0)
            assertTrue(sample()!!.getBoolean("retained"))
            pub.publish(topic,"17.4".toByteArray(),1,true)
            await{sample()?.optDouble("value")==17.4}
            assertFalse(sample()!!.getBoolean("retained"))
        }finally{feed.close();if(pub.isConnected){pub.publish(topic,ByteArray(0),1,true);pub.disconnect()};pub.close()}
    }
    @Test fun configurableCircuitTopics(){
        val defaults=HiveDirectFeed.energyTopics(HiveDirectFeed.Settings("host",1883,"","",false))
        assertEquals("mara/current",defaults["homeassistant/energy/cmara/current"])
        assertEquals("anexos/current",defaults["homeassistant/energia/lavandaria/current"])
        assertEquals("solar/watts",defaults["homeassistant/energy/solar_total/watts"])
        assertEquals("solar/watts",defaults["homeassistant/energy/solar_total/potencia"])
        assertEquals("solar/watts",defaults["homeassistant/energy/solar_total/power"])
        assertEquals("solar/watts",defaults["homeassistant/energia/solar_total/potencia"])
        assertEquals("edp/watts",defaults["homeassistant/energy/edp/watts"])
        assertFalse(defaults.containsKey("homeassistant/energy/edp_power"))
        assertNull(HiveDirectFeed.migrateTopic("edp","homeassistant/energy/edp_power"))
        assertNull(HiveDirectFeed.migrateTopic("solar","homeassistant/solar_energy"))
        assertEquals("homeassistant/energia/solar_total",HiveDirectFeed.migrateTopic("solar","homeassistant/energia/solar_total"))
        val portuguese=HiveDirectFeed.energyTopics(HiveDirectFeed.Settings("host",1883,"","",false,energyOverrides=mapOf("solar" to "homeassistant/energia/solar_total")))
        assertEquals("solar/watts",portuguese["homeassistant/energia/solar_total/potencia"])
        assertEquals(-293.0,HiveDirectFeed.circuitValue("edp/watts","-293")!!,0.0)
        assertNull(HiveDirectFeed.circuitValue("geral/current","NaN"))
        val custom=HiveDirectFeed.energyTopics(HiveDirectFeed.Settings("host",1883,"","",false,energyOverrides=mapOf("geral" to "custom/geral")))
        assertEquals("geral/current",custom["custom/geral/current"])
        assertFalse(custom.containsKey("homeassistant/energia/geral/current"))
        assertFalse(custom.containsKey("homeassistant/energy/geral/current"))
    }
    @Test fun liveLegacyWinsOverRetainedPrimary(){
        val old=JSONObject().put("retained",true).put("primary",true).put("received",1000)
        val live=JSONObject().put("retained",false).put("primary",false).put("received",1001)
        assertTrue(HiveDirectFeed.preferEnergy(old,live,1001))
        assertFalse(HiveDirectFeed.preferEnergy(live,old,1001))
    }
    @Test fun liveSolarAndEdpTopics(){
        val port=System.getenv("HIVE_TEST_BROKER") ?: return
        val feed=HiveDirectFeed()
        val pub=org.eclipse.paho.client.mqttv3.MqttClient("tcp://127.0.0.1:$port","hive-solar-edp-test",org.eclipse.paho.client.mqttv3.persist.MemoryPersistence())
        fun snap()=JSONObject(feed.snapshot())
        fun await(predicate:()->Boolean){val until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12);while(System.nanoTime()<until){if(predicate())return;Thread.sleep(50)};fail("Solar/EDP condition not reached")}
        val solar="homeassistant/energy/solar_total/potencia"
        val edp="homeassistant/energy/edp/watts"
        try{
            pub.connect();feed.start(HiveDirectFeed.Settings("127.0.0.1",port.toInt(),"","",false))
            await{snap().getString("connection")=="CONNECTED"}
            pub.publish(solar,"492.5".toByteArray(),1,false)
            pub.publish(edp,"563.8".toByteArray(),1,false)
            await{snap().getJSONObject("energy").optJSONObject("solar/watts")?.optDouble("value")==492.5&&snap().getJSONObject("energy").optJSONObject("edp/watts")?.optDouble("value")==563.8}
            pub.publish(edp,"null".toByteArray(),1,false)
            await{!snap().getJSONObject("energy").has("edp/watts")}
        }finally{feed.close();if(pub.isConnected)pub.disconnect();pub.close()}
    }
    @Test fun visionAcceleratorMetrics(){
        val d=stats(1000)
        d.put("gpu_usages",JSONObject().put("Intel",JSONObject().put("gpu","22.5%")).put("other",JSONObject().put("gpu","9%")))
        d.put("detectors",JSONObject().put("coral",JSONObject().put("inference_speed",11.12).put("cpu","0.4")))
        d.put("detection_fps",1.1)
        val v=HiveDirectFeed.visionSample(d,false,1000)!!
        assertEquals(22.5,v.getDouble("gpu_percent"),0.0)
        assertEquals(11.12,v.getDouble("coral_inference_ms"),0.0)
        assertEquals(1.1,v.getDouble("ai_detection_fps"),0.0)
        d.remove("gpu_usages")
        assertFalse(HiveDirectFeed.visionSample(d,false,1000)!!.has("gpu_percent"))
        d.put("gpu_usages",JSONObject().put("Intel",JSONObject().put("gpu","")))
        assertFalse(HiveDirectFeed.visionSample(d,false,1000)!!.has("gpu_percent"))
        val h=health(1001).put("detectors",JSONObject().put("coral",JSONObject().put("inference_speed",12.5)))
        val he=HiveDirectFeed.visionSample(h,true,1001)!!
        assertEquals(12.5,he.getDouble("coral_inference_ms"),0.0)
        val merged=HiveDirectFeed.mergeVision(v,he,1001)!!
        assertEquals(22.5,merged.getDouble("gpu_percent"),0.0)
        assertEquals(12.5,merged.getDouble("coral_inference_ms"),0.0)
    }

    @Test fun visionNewTelemetry(){
        val d=JSONObject("""{"schema":"alien.vision.telemetry.v1","sample_timestamp":1000,"interval":60,"system":{"cpu_percent":10,"memory_percent":55},"gpu":{"Intel UHD 620":{"gpu_percent":37.5}},"neural":{"sample_timestamp":999,"state":"complete","device":"GPU","metrics":{"actual_fps":4.98,"steady_p50_ms":10.09,"frames":290,"dropped":457,"rss_mib":504.3,"private":"secret"}}}""")
        val v=HiveDirectFeed.visionSample(d,true,1000)!!
        assertEquals(37.5,v.getDouble("gpu_percent"),0.0)
        assertEquals(4.98,v.getDouble("neural_actual_fps"),0.0)
        assertFalse(v.toString().contains("secret"))
        assertFalse(HiveDirectFeed.mergeVision(null,null,1121,v)!!.has("neural_actual_fps"))
        d.getJSONObject("gpu").getJSONObject("Intel UHD 620").put("gpu_percent",JSONObject.NULL)
        assertFalse(HiveDirectFeed.visionSample(d,true,1000)!!.has("gpu_percent"))
    }
    @Test fun receivesNewTelemetryTopic(){
        val port=System.getenv("HIVE_TEST_BROKER") ?: return
        val feed=HiveDirectFeed()
        val pub=org.eclipse.paho.client.mqttv3.MqttClient("tcp://127.0.0.1:$port","hive-new-telemetry-test",org.eclipse.paho.client.mqttv3.persist.MemoryPersistence())
        try{
            pub.connect();feed.start(HiveDirectFeed.Settings("127.0.0.1",port.toInt(),"","",false,"visiontest"))
            val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12)
            while(System.nanoTime()<deadline&&JSONObject(feed.snapshot()).getString("connection")!="CONNECTED")Thread.sleep(50)
            assertEquals("CONNECTED",JSONObject(feed.snapshot()).getString("connection"))
            val now=System.currentTimeMillis()/1000
            val d=JSONObject().put("schema","alien.vision.telemetry.v1").put("sample_timestamp",now).put("gpu",JSONObject().put("Intel",JSONObject().put("gpu_percent",37.5)))
            pub.publish("visiontest/alien/telemetry",d.toString().toByteArray(),1,false)
            val until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12)
            while(System.nanoTime()<until){
                val snap=JSONObject(feed.snapshot())
                if(snap.getJSONObject("nodes").getJSONObject("vision").optJSONObject("sample")?.optDouble("gpu_percent")==37.5){assertEquals(1,snap.getJSONObject("vision_diag").getInt("telemetry_rx"));return}
                Thread.sleep(50)
            }
            fail("Missing new VISION telemetry")
        }finally{feed.close();if(pub.isConnected)pub.disconnect();pub.close()}
    }

    @Test fun dedicatedGpuStatusAndZero(){
        val d=JSONObject("""{"schema":"alien.vision.gpu.v1","sample_timestamp":1001,"interval":60,"gpu_percent":0,"gpu_status":{"state":"available","source":"intel_gpu_top"}}""")
        val v=HiveDirectFeed.visionSample(d,true,1001)!!
        assertEquals(0.0,v.getDouble("gpu_percent"),0.0)
        assertEquals("intel_gpu_top",v.getString("gpu_source"))
        d.put("sample_timestamp",1002).put("gpu_percent",JSONObject.NULL).put("gpu_status",JSONObject().put("state","no_readable_counters"))
        val bad=HiveDirectFeed.visionSample(d,true,1002)!!
        val merged=HiveDirectFeed.mergeVision(null,null,1002,v,bad)!!
        assertFalse(merged.has("gpu_percent"))
        assertEquals("no_readable_counters",merged.getString("gpu_state"))
    }
}
