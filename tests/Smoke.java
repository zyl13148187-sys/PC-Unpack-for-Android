package cn.pcbox.unpack;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public class Smoke {
    static void ok(boolean b) throws Exception {
        if (!b)
            throw new Exception("Assertion failed");
    }
    static File zip(File dir, String n, String child) throws Exception {
        File f = new File(dir, n);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            z.putNextEntry(new ZipEntry(child));
            z.write("PCBox".getBytes("UTF-8"));
            z.closeEntry();
        }
        return f;
    }
    static File libs, base;
    static Extract go(File src) throws Exception {
        Extract e = new Extract(libs, base, src, base, 6);
        e.execute();
        System.out.println(src.getName() + " -> " + e.engine + " / " + e.stats() + " / " + e.result
            + " / exe=" + e.launch.size());
        return e;
    }
    public static void main(String[] a) throws Exception {
        libs = new File(a[0]);
        base = Files.createTempDirectory(new File(a[1]).toPath(), "test-").toFile();
        File orig = zip(base, "小 测试.zip", "游戏/Game.exe");
        Extract e = go(orig);
        ok(e.launch.size() == 1 && new File(e.candidate(0)).length() == 5);
        ok(!go(orig).result.equals(e.result));
        try {
            go(zip(base, "bad.zip", "../escape.txt"));
            throw new AssertionError();
        } catch (IOException expected) {
            System.out.println("Blocked: " + expected);
            ok(!new File(base, "escape.txt").exists());
        }
        for (String s : new String[] {"/absolute", "D:\\data", "..\\evil", "dir/../other"}) {
            try {
                Extract.safe(s);
                throw new AssertionError();
            } catch (IOException expected) {
            }
        }
        try {
            Extract.requireFirst("bad.part02.rar");
            throw new AssertionError();
        } catch (IOException expected) {
        }
        Extract stop = new Extract(libs, base, orig, base, 4);
        stop.cancel();
        try {
            stop.execute();
            throw new AssertionError();
        } catch (InterruptedIOException expected) {
        }
        System.out.println("PASS: unicode, no overwrite, traversal, volume, cancel");
        for (int i = 2; i < a.length; i++) {
            Extract x = go(new File(a[i]));
            ok(x.files > 0);
        }
    }
}
