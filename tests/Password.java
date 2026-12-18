package cn.pcbox.unpack;
import java.io.*;
import java.nio.file.*;

// Encrypted-archive flow: no password -> ask, wrong password -> ask, right password -> extract.
public class Password {
    static void ok(boolean b, String m) throws Exception {
        if (!b) throw new AssertionError("FAIL: " + m);
        System.out.println("PASS: " + m);
    }
    static File make(File dir) throws IOException {
        File f = new File(dir, "payload.txt");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) {
            w.write("PCBox password test\n");
        }
        return f;
    }
    static File encrypt(File libs, File dir, File src, String pw, String[] extra) throws Exception {
        String[] cmd = new String[8 + extra.length];
        int i = 0;
        cmd[i++] = new File(libs, "lib7zz.so").getAbsolutePath();
        cmd[i++] = "a";
        cmd[i++] = "-p" + pw;
        for (String e : extra) cmd[i++] = e;
        cmd[i++] = "--";
        cmd[i++] = new File(dir, extra[0].equals("-tzip") ? "locked.zip" : "locked.7z").getAbsolutePath();
        cmd[i++] = src.getAbsolutePath();
        ProcessBuilder b = new ProcessBuilder(java.util.Arrays.copyOf(cmd, i)).redirectErrorStream(true);
        b.environment().put("LD_LIBRARY_PATH", libs.getAbsolutePath());
        Process p = b.start();
        p.getOutputStream().close();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        for (int n; (n = p.getInputStream().read(chunk)) > 0;) buf.write(chunk, 0, n);
        String out = new String(buf.toByteArray(), "UTF-8");
        if (p.waitFor() != 0) throw new IOException("build failed: " + out);
        return new File(dir, extra[0].equals("-tzip") ? "locked.zip" : "locked.7z");
    }
    static void expectAsk(File libs, File dir, File arc, String pw, String note) throws Exception {
        Extract e = new Extract(libs, dir, arc, dir, 6);
        e.password = pw;
        try {
            e.execute();
            throw new AssertionError("expected NeedPassword: " + note);
        } catch (Extract.NeedPassword n) {
            ok(true, note + " → " + n.getMessage().split("\n")[0]);
        }
    }
    public static void main(String[] a) throws Exception {
        File libs = new File(a[0]);
        File base = Files.createTempDirectory(new File(a[1]).toPath(), "pw-").toFile();
        File payload = make(base);
        File seven = encrypt(libs, base, payload, "Secret123", new String[] {"-t7z", "-mhe=on"});
        File zip = encrypt(libs, base, payload, "Secret123", new String[] {"-tzip"});
        expectAsk(libs, base, seven, "", "加密 7z（加密包头）无密码");
        expectAsk(libs, base, seven, "wrong-one", "加密 7z 密码错误");
        expectAsk(libs, base, zip, "", "加密 ZIP 无密码");
        expectAsk(libs, base, zip, "wrong-one", "加密 ZIP 密码错误");
        Extract r = new Extract(libs, base, seven, base, 6);
        r.password = "Secret123";
        r.execute();
        ok(r.result != null && r.files >= 1, "加密 7z 正确密码解包成功");
        Extract z = new Extract(libs, base, zip, base, 6);
        z.password = "Secret123";
        z.execute();
        ok(z.result != null && z.files >= 1, "加密 ZIP 正确密码解包成功");
        // Same task object retried after the user types the password.
        Extract t = new Extract(libs, base, seven, base, 6);
        try {
            t.execute();
            throw new AssertionError("expected password prompt");
        } catch (Extract.NeedPassword n) {
            t.reset();
            t.password = "Secret123";
            t.execute();
            ok(t.result != null && t.files >= 1, "同一任务输入密码后重试成功");
        }
        ok(!new String(java.nio.file.Files.readAllBytes(
               java.nio.file.Paths.get(t.result.getAbsolutePath(), "payload.txt")), "UTF-8").isEmpty(),
           "重试结果内容可读");
    }
}
