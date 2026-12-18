package cn.pcbox.unpack;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;

/** Read-only source verification: find the small checksum manifest shipped beside a package. */
final class SourceCheck {
    private SourceCheck() {}
    private static final Pattern JSON = Pattern.compile("\"([^\"\\r\\n]{1,260})\"\\s*:\\s*\"([0-9A-Fa-f]{32})\"");
    private static final Pattern LINE = Pattern.compile("(?m)^([0-9A-Fa-f]{32})[ \\t]+\\*?(\\S[^\\r\\n]*?)\\s*$");

    static boolean looksLikeManifest(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".bat") || n.endsWith(".cmd") || n.endsWith(".txt") || n.endsWith(".md5")
            || n.endsWith(".sfv") || n.endsWith(".sha1") || n.endsWith(".json") || n.endsWith(".ini"))
            return true;
        return n.contains("校验") || n.contains("md5") || n.contains("checksum");
    }

    private static String baseName(File archive) {
        String n = archive.getName();
        String s = n.replaceFirst("(?i)(?:\\.part\\d+)?\\.(?:exe|rar|bin|7z|zip|001)$", "");
        if (s.equals(n) || s.isEmpty()) s = Extract.stem(n);
        return s;
    }

    private static void add(Map<String, String> out, String name, String hash) {
        if (name == null || name.isEmpty() || name.length() > 260 || name.contains("/") || name.contains("\\")
            || name.contains("\u0000") || name.equals(".") || name.equals(".."))
            return;
        out.putIfAbsent(name, hash.toUpperCase(Locale.ROOT));
    }

    private static Map<String, String> manifest(File archive) {
        Map<String, String> out = new LinkedHashMap<>();
        File dir = archive.getParentFile();
        if (dir == null) return out;
        File[] siblings = dir.listFiles();
        if (siblings == null) return out;
        for (File f : siblings) {
            if (!f.isFile() || f.equals(archive) || f.length() < 32 || f.length() > 2L * 1024 * 1024
                || Files.isSymbolicLink(f.toPath()) || !looksLikeManifest(f))
                continue;
            byte[] data;
            try {
                data = Files.readAllBytes(f.toPath());
            } catch (IOException e) {
                continue;
            }
            String[] encs = {"UTF-8", "UTF-16LE", "GB18030", "ISO-8859-1"};
            for (String enc : encs) {
                String text;
                try {
                    text = new String(data, Charset.forName(enc));
                } catch (Exception e) {
                    continue;
                }
                Matcher m = JSON.matcher(text);
                while (m.find()) add(out, m.group(1), m.group(2));
                m = LINE.matcher(text);
                while (m.find()) add(out, m.group(2), m.group(1));
            }
        }
        return out;
    }

    private static String md5(File f, Extract task) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("MD5");
        } catch (Exception e) {
            throw new IOException("无法初始化 MD5", e);
        }
        byte[] buf = new byte[1024 * 1024];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                task.check();
                md.update(buf, 0, n);
            }
        }
        StringBuilder s = new StringBuilder();
        for (byte b : md.digest()) s.append(String.format(Locale.ROOT, "%02X", b & 255));
        return s.toString();
    }

    /**
     * After a failed extraction, verify related volumes against a checksum manifest found
     * beside the source. Returns an empty string when no usable manifest was found.
     */
    static String redownloadList(Extract task, File archive) throws IOException {
        if (archive == null || archive.getParentFile() == null) return "";
        Map<String, String> all = manifest(archive);
        if (all.isEmpty()) return "";
        String base = baseName(archive);
        ArrayList<String> names = new ArrayList<>();
        for (String n : all.keySet())
            if (n.equals(base) || n.startsWith(base + ".") || n.startsWith(base + "_")
                || n.startsWith(base + "-"))
                names.add(n);
        if (names.isEmpty()) return "";
        Collections.sort(names);
        long totalBytes = 0;
        for (String n : names) {
            File f = new File(archive.getParentFile(), n);
            if (f.isFile() && !Files.isSymbolicLink(f.toPath())) totalBytes += f.length();
        }
        ArrayList<String> bad = new ArrayList<>();
        long doneBytes = 0;
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            task.phase = "校验分卷 " + (i + 1) + "/" + names.size();
            task.percent = totalBytes > 0 ? (int)Math.min(99, doneBytes * 100 / totalBytes) : -1;
            File f = new File(archive.getParentFile(), name);
            if (!f.isFile() || Files.isSymbolicLink(f.toPath())) {
                bad.add(name);
                continue;
            }
            if (!md5(f, task).equalsIgnoreCase(all.get(name))) bad.add(name);
            doneBytes += f.length();
        }
        if (bad.isEmpty()) return "";
        StringBuilder s = new StringBuilder("需要重新下载：");
        for (String name : bad) s.append("\n").append(name);
        return s.toString();
    }
}
