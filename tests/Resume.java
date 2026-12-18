package cn.pcbox.unpack;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;

/** Small real RAR5 fixture: reuse complete files, re-extract damaged ones, and read source MD5 manifests. */
public class Resume {
    static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }
    static void copyTree(File from, File to) throws IOException {
        if (from.isDirectory()) {
            if (!to.mkdirs() && !to.isDirectory()) throw new IOException("mkdir");
            File[] kids = from.listFiles();
            if (kids != null) for (File k : kids) copyTree(k, new File(to, k.getName()));
        } else {
            Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
    static File createUnfinished(File root, File src, File libs) throws Exception {
        Extract one = new Extract(libs, root, src, root, 6);
        one.execute();
        check(one.result != null && one.result.isDirectory(), "initial extraction");
        File unfinished = new File(root, "未完成-Demo.part0-test00001");
        if (!one.result.renameTo(unfinished)) throw new IOException("rename unfinished");
        check(Extract.findUnfinished(src, root) != null, "findUnfinished");
        return unfinished;
    }
    static Extract resume(File root, File src, File libs) throws Exception {
        File old = Extract.findUnfinished(src, root);
        check(old != null, "old directory not found");
        Extract resume = new Extract(libs, root, src, root, 6);
        resume.resumeDir = old;
        resume.execute();
        check(resume.result != null && resume.result.isDirectory(), "resume result");
        return resume;
    }
    static String md5(File f) throws Exception {
        return String.format("%032X", new java.math.BigInteger(1, MessageDigest.getInstance("MD5").digest(Files.readAllBytes(f.toPath()))));
    }
    public static void main(String[] args) throws Exception {
        File libs = new File(args[0]);
        File fixtures = new File(args[1], "rar-mini");
        File root = Files.createTempDirectory(new File(args[2]).toPath(), "resume-").toFile();
        File src = new File(fixtures, "Demo.part0.exe");
        check(Extract.canResumeName(src.getName()), "resume name");
        // A: truncated file is re-extracted; the untouched file keeps its mtime.
        File old = createUnfinished(root, src, libs);
        File big = new File(old, "vols/bigfile.txt");
        File small = new File(old, "vols/smallfile.txt");
        try (RandomAccessFile raf = new RandomAccessFile(big, "rw")) { raf.setLength(1000); }
        long stamp = 1234567890000L;
        small.setLastModified(stamp);
        Extract a = resume(root, src, libs);
        check(new File(a.result, "vols/bigfile.txt").length() == 205000, "truncated file restored");
        check(new File(a.result, "vols/smallfile.txt").lastModified() == stamp, "complete file reused");
        check(a.reusedFiles == 1 && a.engine.contains("续解"), "reuse counters/engine");
        // B: same-size corruption is detected by CRC and re-extracted too.
        File root2 = Files.createTempDirectory(new File(args[2]).toPath(), "resume2-").toFile();
        File old2 = createUnfinished(root2, src, libs);
        File small2 = new File(old2, "vols/smallfile.txt");
        byte[] bad = Files.readAllBytes(small2.toPath()); bad[0] ^= 0x5a;
        Files.write(small2.toPath(), bad);
        Extract b = resume(root2, src, libs);
        check(new File(b.result, "vols/smallfile.txt").length() == 2050, "corrupt file restored");
        check(b.reusedFiles == 1 && b.reusedBytes == 205000, "large complete file reused");
        // C: source MD5 manifest names the bad volume.
        File dir = Files.createTempDirectory(new File(args[2]).toPath(), "manifest-").toFile();
        File a0 = new File(dir, "Demo.part0.exe"), a1 = new File(dir, "Demo.part1.bin"), a2 = new File(dir, "Demo.part2.bin");
        Files.write(a0.toPath(), "a".getBytes(StandardCharsets.UTF_8));
        Files.write(a1.toPath(), "b".getBytes(StandardCharsets.UTF_8));
        Files.write(a2.toPath(), "c".getBytes(StandardCharsets.UTF_8));
        String json = "\"Demo.part0.exe\": \"" + md5(a0) + "\",\n\"Demo.part1.bin\": \"" + md5(a1) + "\",\n\"Demo.part2.bin\": \"" + md5(a2) + "\"\n";
        Files.write(new File(dir, "点我校验文件完整性.bat").toPath(), json.getBytes(StandardCharsets.UTF_8));
        Files.write(a1.toPath(), "X".getBytes(StandardCharsets.UTF_8));
        Extract c = new Extract(libs, dir, a0, dir, 6);
        String advice = SourceCheck.redownloadList(c, a0);
        check(advice.contains("Demo.part1.bin") && !advice.contains("Demo.part2.bin"), "manifest mismatch: " + advice);
        Files.write(a1.toPath(), "b".getBytes(StandardCharsets.UTF_8));
        check(SourceCheck.redownloadList(c, a0).isEmpty(), "manifest clean");
        System.out.println("PASS: resume reuses CRC-valid files, re-extracts truncated/corrupt files, reports bad source volume");
    }
}
