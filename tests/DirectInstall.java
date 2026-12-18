package cn.pcbox.unpack;

import java.io.*;
import java.nio.file.Files;

/** Optional integration test. Supply libs, an empty test root and an EXE with its original BIN. */
public class DirectInstall {
    static void require(boolean b, String what) {
        if (!b) throw new AssertionError(what);
    }
    public static void main(String[] args) throws Exception {
        File libs = new File(args[0]), root = new File(args[1]), exe = new File(args[2]);
        File cache = Files.createTempDirectory(root.toPath(), "cache-").toFile();
        File output = Files.createTempDirectory(root.toPath(), "PCGames-").toFile();
        XdGame xd = XdGame.inspect(exe);
        require(xd != null && XdGame.inspect(xd.data).md5.equals(xd.md5), "Pair detection");
        File existing = new File(output, xd.directory);
        require(existing.mkdir(), "test output");
        File save = new File(existing, "save.dat");
        Files.write(save.toPath(), new byte[]{42});
        Extract task = new Extract(libs, cache, exe, output, 6);
        task.expectedMd5 = xd.md5;
        task.expectedDir = xd.directory;
        task.execute();
        require(task.installed && task.percent == 100, "install completion");
        require(task.files == xd.sizes.size() && task.written == xd.installed, "manifest totals");
        require(task.result.getName().equals(xd.directory + " (2)") && Files.readAllBytes(save.toPath())[0] == 42, "no overwrite");
        File main = new File(task.candidate(0));
        require(main.equals(new File(task.result, xd.executable)), "manifest launch path");
        try (DataInputStream in = new DataInputStream(new FileInputStream(main))) {
            require(in.readUnsignedShort() == 0x4d5a, "real PE entry");
        }
        require(cache.list().length == 0, "temp cleanup");
        System.out.println("PASS: " + task.engine + " / " + task.stats() + " / " + task.written + " bytes / " + task.candidate(0));
    }
}
