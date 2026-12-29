package cool.ibukifuuko.nagisafetch;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
public final class SocCatalogTest {
    private static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("case "+(checks+1));checks++;}
    static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static void reject(SocStore db,byte[] data){try{db.install(data);throw new AssertionError("bad update accepted");}catch(IOException ok){checks++;}}
    public static void main(String[] argv)throws Exception{
        Path asset=Paths.get(argv[0]);String json=new String(Files.readAllBytes(asset),StandardCharsets.UTF_8);
        File dir=Files.createTempDirectory("nf-tests").toFile();SocStore db=new SocStore(Files.newInputStream(asset),dir);
        SocCatalog c=db.active;System.out.println(db.summary());
        for(String code:new String[]{"8750"," SM8750 ","sm8750-ab","SM8750-AC","SM8750_AA","Qualcomm Technologies, Inc SM8750","Qualcomm 8750","SM 8750"}){
            String hit=c.identify(code,"qcom","sun","Qualcomm");System.out.println(code+" -> "+hit);
            check(hit.contains("Snapdragon 8 Elite")&&hit.contains("骁龙 8 至尊版")&&hit.contains("SM8750"));
        }
        check(c.identify("","8750","","unknown").contains("Elite"));
        check(c.identify("unknown","qcom","SM8750","unknown").contains("Elite"));
        check(!c.identify("8750","","","Mediatek").contains("Elite"));
        for(String id:new String[]{"MT8750","SM87500","phone8750","98750","ABC-8750","XSM8750","SM8750Pro"})check(!c.identify(id,"qcom","","Qualcomm").contains("Elite"));
        check(c.identify("8750","mt6878","","").contains("7300 / 7400"));
        check(c.identify("SM8650","","","").contains("8 Gen 3"));
        check(c.identify("Kirin 9000S","","","").contains("麒麟"));
        check(c.identify(null,null,null,null).equals("未知平台"));
        check(c.identify("SOC-NEW","","","").equals("SOC-NEW"));
        check(!db.install(utf(json)));
        String next=json.replace("\"revision\": 1","\"revision\": 2").replace("\"models\": {","\"models\": {\n    \"TEST100\": \"Example\",");
        check(db.install(utf(next)));check(!db.install(utf(json)));
        SocStore offline=new SocStore(Files.newInputStream(asset),dir);
        check(offline.active.identify("TEST100","","","").contains("Example"));
        reject(db,utf("<html>login</html>"));reject(db,utf(next.replace("\"schema\": 1","\"schema\": 2")));
        reject(db,utf(next.replace("\"TEST100\"","\"SM8750\"")));reject(db,utf(next.replace("Example","$(id)")));
        reject(db,utf(next.replace("\"8750\": \"SM8750\"","\"8750\": \"SM8650\"")));
        reject(db,utf(next+"{}"));reject(db,new byte[SocCatalog.LIMIT+1]);reject(db,new byte[]{(byte)0xff});
        try{SocStore.bytes(new ByteArrayInputStream(new byte[SocCatalog.LIMIT+1]));throw new AssertionError();}catch(IOException expected){checks++;}
        check(new SocStore(Files.newInputStream(asset),dir).active.revision==2);
        db.reset();check(db.active==db.builtin && !db.active.models.containsKey("TEST100"));
        db.install(utf(next));Files.write(dir.toPath().resolve("soc-schema1.json"),utf("{"));
        SocStore recovered=new SocStore(Files.newInputStream(asset),dir);check(recovered.active==recovered.builtin);recovered.reset();Files.delete(dir.toPath());
        System.out.println("SoC and cache checks passed: "+checks);
    }
}
