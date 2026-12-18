package cn.pcbox.unpack;
import java.io.*;
import java.nio.file.*;

// Installer packages must be named as such instead of being reported as a broken archive.
public class Installer {
    static void ok(boolean b, String m) throws Exception {
        if (!b) throw new AssertionError("FAIL: " + m);
        System.out.println("PASS: " + m);
    }
    static File write(File dir, String name, byte[] data) throws IOException {
        File f = new File(dir, name);
        try (OutputStream o = new FileOutputStream(f)) { o.write(data); }
        return f;
    }
    static String reject(File libs, File dir, File target) throws Exception {
        Extract e = new Extract(libs, dir, target, dir, 6);
        try { e.execute(); throw new AssertionError("expected rejection: " + target.getName()); }
        catch (Extract.NeedPassword p) { throw new AssertionError("should not ask for password");
        } catch (IOException x) { return x.getMessage(); }
    }
    public static void main(String[] a) throws Exception {
        File libs = new File(a[0]);
        File base = Files.createTempDirectory(new File(a[1]).toPath(), "inst-").toFile();
        byte[] magic = {0x58, 0x44, 0x47, 0x41, 0x4d, 0x45, 0x01, 0x00, 0x7f, 0x11, 0x22, 0x33};
        File exe = write(base, "GAME18388.exe", new byte[] {0x4d, 0x5a, (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0});
        write(base, "GAME18388.bin", magic);
        String m1 = reject(libs, base, exe);
        ok(m1.contains("XDGAME") && m1.contains("GAME18388.bin") && m1.contains("清单"), "无有效清单时拒绝安装");
        String m2 = reject(libs, base, new File(base, "GAME18388.bin"));
        ok(m2.contains("XDGAME") && m2.contains("安装"), "直接选择数据文件时同样给出指引");
        ok(!m1.contains("损坏") && !m2.contains("损坏"), "不再误报为压缩包损坏");
        String manifest = "MZ<PackageManifest><FormatVersion>2</FormatVersion><DirectoryName>Game</DirectoryName>"
            + "<Executable>Game.exe</Executable><ArchiveFormat>rar</ArchiveFormat><ArchiveRoot />"
            + "<InstalledBytes>4</InstalledBytes><Parts><ArchivePart><Name>GAME18388.bin</Name>"
            + "<Size>32</Size><Md5>00000000000000000000000000000000</Md5></ArchivePart></Parts>"
            + "<Files><PackageFile><Path>Game.exe</Path><Size>4</Size></PackageFile></Files></PackageManifest>";
        write(base, exe.getName(), manifest.getBytes("UTF-8"));
        ok(reject(libs, base, exe).contains("大小"), "截断数据不安装");
        File bin = write(base, "GAME18388.bin", java.util.Arrays.copyOf(magic, 32));
        ok(reject(libs, base, bin).contains("MD5"), "同大小错误数据不安装");
        ok(base.listFiles(f -> f.getName().startsWith(Extract.TEMP_PREFIX)).length == 0, "失败后清理临时归档");
        write(base, exe.getName(), manifest.replace("Game.exe", "../Game.exe").getBytes("UTF-8"));
        ok(reject(libs, base, exe).contains("XDGAME"), "不接收越界文件路径");
        write(base, exe.getName(), manifest.replace(">Game<", ">../escape<").getBytes("UTF-8"));
        ok(reject(libs, base, exe).contains("越界"), "不接收越界安装目录");
        write(base, exe.getName(), manifest.replace("<Files>", "<!DOCTYPE x><Files>").getBytes("UTF-8"));
        ok(reject(libs, base, exe).contains("声明"), "拒绝 XML 外部声明");
        write(base, exe.getName(), manifest.getBytes("UTF-8"));
        File limited = new File(base.getPath()) { public long getUsableSpace() { return 0; } };
        ok(reject(libs, limited, exe).contains("空间不足"), "空间不足不创建安装目录");
        Extract changed = new Extract(libs, base, exe, base, 6);
        changed.expectedMd5 = "other";
        try { changed.execute(); throw new AssertionError(); }
        catch (IOException err) { ok(err.getMessage().contains("改变"), "拒绝队列中被替换的安装包"); }
        // A normal zip with a sibling bin must still extract.
        File zip = new File(base, "normal.zip");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new FileOutputStream(zip))) {
            z.putNextEntry(new java.util.zip.ZipEntry("Game.exe"));
            z.write(new byte[] {1, 2, 3, 4});
            z.closeEntry();
        }
        write(base, "normal.bin", new byte[] {0x52, 0x61, 0x72, 0x21, 0x1a, 0x07, 0x01, 0x00});
        Extract e = new Extract(libs, base, zip, base, 6);
        e.execute();
        ok(e.result != null, "普通 ZIP 不受影响，仍可正常解包");
    }
}
