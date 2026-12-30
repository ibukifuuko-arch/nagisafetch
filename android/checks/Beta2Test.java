package cool.ibukifuuko.nagisafetch;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class Beta2Test {
    private static String extension(String key, int spec) {
        return VulkanStats.extension(Arrays.copyOf(key.getBytes(StandardCharsets.US_ASCII),256),spec);
    }
    public static void main(String[] args) throws Exception {
        int api = 1<<22 | 3<<12 | 247;
        String gpu="Mali-G615 MC2", gl="OpenGL ES 3.2 v1.r44p1-00test";
        String[] rows={extension("VK_KHR_swapchain",70),extension("VK_EXT_test",-1)};
        VulkanStats v=VulkanStats.measured(api,184553472,gpu,0x13B5,rows);
        assert v.api.startsWith("1.3.247") && v.hex().equals("0x0B001000");
        assert v.mali("ARM",gpu,gl).equals("r44p1（44.1.0）");
        assert v.mali("ARM",gpu,"r44p2").isEmpty() && v.mali("ARM",gpu,"r45p1").isEmpty();
        assert v.mali("ARM","Mali-G615 MC3",gl).isEmpty() && v.mali("Other",gpu,gl).isEmpty();
        assert v.mali("ARM",gpu,null).isEmpty();
        assert VulkanStats.measured(api,184553472,gpu,0x10DE,null).mali("ARM",gpu,gl).isEmpty();
        assert VulkanStats.measured(api,184553472,"Adreno",0x13B5,null).mali("ARM","Adreno",gl).isEmpty();
        assert VulkanStats.declared(api).search("").isEmpty();
        assert rows[1].equals("VK_EXT_test\nspecVersion 4294967295");
        assert v.extensions.equals("2 个") && v.search(" ").size()==2 && v.search(" SwAp ").get(0).equals(rows[0]);
        assert v.search("70").size()==1 && v.search("missing").isEmpty();
        assert extension("",1)==null && extension("VK_BAD\nname",1)==null;
        byte[] bad=new byte[256]; Arrays.fill(bad,(byte)'a'); assert VulkanStats.extension(bad,0)==null;
        String dev="maliHz=1228000000\n";
        String ged="gedClock=34 531000\ngedLoad=3 0 97\n";
        String opp="gpuStatus1=[GPU   OPP]      Index: 46, Freq:  265000, Volt:  52500, Vsram:  75000\n";
        String real="gpuStatus4=[GPU   REALOPP]  FmeterFreq:  264976, Con1Freq:  265000, ReguVolt:  52500, ReguVsram:  75000\n";
        Metrics m=new Metrics();
        assert m.parse(dev).value("GPU 频率").equals("1228.0 MHz · devfreq");
        assert m.parse(dev+opp).value("GPU 频率").equals("265.0 MHz · GPU OPP");
        assert m.parse(dev+ged+opp).value("GPU 频率").equals("531.0 MHz · GED");
        String frame=DeviceProbe.receive(new java.io.StringReader("NF_ROOT\n"+dev+ged+opp+real+"NF_END\n"),false);
        assert m.parse(frame).value("GPU 频率").equals("265.0 MHz · FmeterFreq");
        assert m.parse(frame).value("GPU 负载").equals("3% · GED");
        assert GpuReadings.opp(real.substring(11),true)==264976000;
        assert m.parse(dev+ged+real.replace("264976","0")).value("GPU 频率").equals("0.0 MHz · FmeterFreq");
        assert m.parse(real.replace("GPU","STACK")).value("GPU 频率").equals(Live.NA);
        assert m.parse("gedClock=denied\ngedLoad=0 0 100").value("GPU 负载").equals("0% · GED");
        GpuNodes local=GpuNodes.collect(p->p.endsWith("current_freqency")?"34 531000":p.endsWith("cur_freq")?"1228000000":null,null);
        assert local.hz==531000000 && local.source.equals("GED");
        System.out.println("BETA2_OK Vulkan driver / extensions / search / GPU frames");
    }
}
