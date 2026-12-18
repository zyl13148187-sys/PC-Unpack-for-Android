package cn.pcbox.unpack;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Demo.part1.bin through Demo.part3.bin: an existing three-volume RAR5 text fixture. */
public class VolumeStage {
    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory(new File(args[1]).toPath(), "stage-").toFile();
        StringBuilder xml = new StringBuilder("MZ<PackageManifest><FormatVersion>2</FormatVersion>"
            + "<DirectoryName>Demo</DirectoryName><Executable>Demo.exe</Executable><ArchiveFormat>rar</ArchiveFormat>"
            + "<InstalledBytes>207050</InstalledBytes><Parts>");
        for (int i=1; i<=3; i++) {
            byte[] bytes = Files.readAllBytes(new File(args[2], "Demo.part" + i + ".bin").toPath());
            System.arraycopy(new byte[]{'X','D','G','A','M','E',1,0}, 0, bytes, 0, 8);
            if (i<3) bytes = Arrays.copyOf(bytes, bytes.length+4096);
            String name = "Demo.part0" + i + ".bin";
            Files.write(new File(root, name).toPath(), bytes, StandardOpenOption.CREATE_NEW);
            StringBuilder hash = new StringBuilder();
            for (byte b : MessageDigest.getInstance("MD5").digest(bytes)) hash.append(String.format("%02x", b & 255));
            xml.append("<ArchivePart><Name>"+name+"</Name><Size>"+bytes.length+"</Size><Md5>"+hash+"</Md5></ArchivePart>");
        }
        // Only exercise the staging/engine layer: fixture contains text, not a runnable game.
        xml.append("</Parts><Files><PackageFile><Path>Demo.exe</Path><Size>207050</Size></PackageFile></Files></PackageManifest>");
        File exe = new File(root, "Demo.part00.exe");
        Files.write(exe.toPath(), xml.toString().getBytes("UTF-8"));
        XdGame xd = XdGame.inspect(exe);
        if (!xd.md5.equals(XdGame.inspect(new File(root, "Demo.part02.bin")).md5)) throw new AssertionError();
        File libs = new File(args[0]);
        ArrayList<File> temps = new ArrayList<>();
        File first = xd.prepare(new Extract(libs,root,exe,root,6),temps);
        // The fixture already had 15 zero bytes after the end marker before the extra test padding.
        if (temps.size()!=3 || first.length()!=102385 || temps.get(1).length()!=102385
                || temps.get(2).length()!=11384) throw new AssertionError("volume padding");
        Extract extract = new Extract(libs,root,first,root,6);
        extract.execute();
        if (extract.written!=207050 || extract.files!=2) throw new AssertionError("RAR extraction");
        System.out.println("PASS: XDGAME staging, padding, 3 volumes, both files decoded and CRC checked");
    }
}
