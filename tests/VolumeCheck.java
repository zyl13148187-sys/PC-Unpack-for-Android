package cn.pcbox.unpack;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

/** Verify a known incomplete set without creating game data or launching any EXE. */
public class VolumeCheck {
    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory(new File(args[1]).toPath(), "verify-").toFile();
        File exe = new File(args[2]);
        XdGame p = XdGame.inspect(exe, true);
        System.out.println(p.directory + " parts=" + p.parts.size() + " entries=" + p.count + " size=" + p.installed + " packed=" + p.packed + " main=" + p.executable);
        File target = new File(dir.getPath()) { public long getUsableSpace() { return 0; } };
        File last = p.parts.get(p.parts.size()-1).source;
        Extract task = new Extract(new File(args[0]), dir, last, target, 6);
        task.expectedMd5 = p.md5;
        task.expectedDir = p.directory;
        try { task.execute(); throw new AssertionError("unexpected success"); }
        catch (IOException e) {
            String[] lines = e.getMessage().split("\n");
            System.out.println(e.getMessage());
            if (!lines[0].contains("MD5") || !Arrays.equals(Arrays.copyOfRange(lines,1,lines.length),Arrays.copyOfRange(args,3,args.length))) throw e;
            if (dir.list().length != 0 || task.partial != null || task.result != null) throw new AssertionError("unexpected output");
            System.out.println("PASS: preview, last BIN, exact mismatches, no output");
        }
    }
}
