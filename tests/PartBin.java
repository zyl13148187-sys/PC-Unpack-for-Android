package cn.pcbox.unpack;
import java.io.*;
import java.nio.file.*;

// Runs the real controller through preflight only. The zero-space target blocks extraction.
public class PartBin {
    public static void main(String[] a) throws Exception {
        File root=Files.createTempDirectory(new File(a[1]).toPath(),"rar-preflight-").toFile();
        File target=new File(root.getPath()) { public long getUsableSpace(){return 0;} };
        boolean failed=false;
        for (int i=2;i<a.length;i++) {
            File input=new File(a[i]);
            Extract e=new Extract(new File(a[0]),root,input,target,6);
            try {e.execute();throw new AssertionError("preflight bypassed");}
            catch(IOException err) {
                boolean pass=err.getMessage().startsWith("空间不足") && e.engine.contains("RAR") && e.entries>0 && e.total>0 && e.partial==null;
                System.out.println(input.getName()+" : "+(pass?"PASS":"FAIL")+" / "+e.engine+" / "+e.entries+" / "+e.total+" / "+err.getMessage().split("\n")[0]);
                failed|=!pass;
            }
        }
        if(failed)throw new AssertionError("the input did not reach the RAR preflight");
    }
}
