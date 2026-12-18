package cn.pcbox.unpack;
import java.io.File;
// Run a full, read-only archive test; the expected failure must survive later progress updates.
public final class DamageReport {
    public static void main(String[] a) throws Exception {
        File dir=new File(a[1]);
        Extract e=new Extract(new File(a[0]),dir,new File(a[2]),dir,6);
        e.engine="7-Zip";
        int rc=e.run(null,e.binary("7zz"),"t","-mmt=6","-bsp1","-bso0","-bse2","-sccUTF-8","-spd","--",e.src.getAbsolutePath());
        String error=e.problem().getMessage();
        System.out.println("exit="+rc+" / named item="+error.contains(a[3])+" / message="+error.split("\n")[0]);
        if(rc==0||!error.contains(a[3])||!error.contains("数据校验"))throw new AssertionError("original damage not identified");
    }
}
