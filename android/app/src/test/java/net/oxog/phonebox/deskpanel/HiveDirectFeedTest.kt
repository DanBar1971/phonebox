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
}
