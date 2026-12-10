package net.oxog.phonebox.deskpanel
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
class HiveDirectFeedTest {
    private fun sample()=JSONObject().put("schema","nexo.hive.telemetry.v1").put("node","nexo").put("ts",1000).put("cpu_percent",0).put("ram_percent",37)
    @Test fun acceptsValidZeroAndRejectsOld(){assertEquals(0.0,HiveDirectFeed.validate("nexo",sample(),1000)!!.getDouble("cpu_percent"),0.0);assertNull(HiveDirectFeed.validate("nexo",sample(),1091))}
    @Test fun rejectsWrongNodeAndFuture(){assertNull(HiveDirectFeed.validate("logos",sample(),1000));assertNull(HiveDirectFeed.validate("nexo",sample(),989))}
    @Test fun omitsInvalidAndPrivateFields(){val safe=HiveDirectFeed.validate("nexo",sample().put("disk_percent",999).put("secret","no").put("cpu_percent","4"),1000)!!;assertFalse(safe.has("disk_percent"));assertFalse(safe.has("secret"));assertFalse(safe.has("cpu_percent"))}
}
