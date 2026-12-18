package cn.pcbox.unpack;
import java.io.*;
import java.nio.file.*;
public class Negative {
    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory(new File(args[1]).toPath(), "negative-").toFile();
        for (int i = 2; i < args.length; i++) {
            File src = new File(args[i]);
            if (!src.isFile())
                throw new AssertionError("missing test file " + src);
            Extract t = new Extract(new File(args[0]), root, src, root, 4);
            try {
                t.execute();
                throw new AssertionError("Unexpected success: " + src);
            } catch (IOException e) {
                if (t.result != null)
                    throw new AssertionError("unexpected output");
                System.out.println("rejected " + src.getName() + ": " + e.getMessage().split("\n")[0]);
            }
        }
    }
}
