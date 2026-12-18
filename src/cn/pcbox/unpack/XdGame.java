package cn.pcbox.unpack;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Local portable installs only. Never follow links, options or actions from the EXE. */
final class XdGame {
    private static final byte[] MAGIC = {'X','D','G','A','M','E',1,0};
    private static final byte[] RAR5 = {'R','a','r','!',26,7,1,0};
    private static final byte[] NEXT = {(byte)0x8b,0x47,0x51,0x26,3,5,4,1};
    private static final Pattern BAD = Pattern.compile("[\\p{Cntrl}<>\"|?*]");
    private static final int LIMIT = 64 << 20;
    final File data;
    final String directory, executable, md5;
    final long installed, packed;
    final Map<String, Long> sizes;
    final List<Part> parts;
    final int count;
    static final class Part {
        final String name, hash;
        final long size;
        File source;
        Part(String name, String size, String hash) {
            this.name = name;
            this.size = Long.parseLong(size);
            this.hash = hash.toLowerCase(Locale.ROOT);
        }
    }
    private static boolean regular(File f) {
        return f.isFile() && f.canRead() && !Files.isSymbolicLink(f.toPath());
    }
    private static boolean marked(File f) throws IOException {
        if (!regular(f) || f.length() < 6) return false;
        try (InputStream in = new BufferedInputStream(new FileInputStream(f), 32)) {
            for (int i = 0; i < 6; i++) if (in.read() != MAGIC[i]) return false;
            if (in.read() != 1 || in.read() != 0) throw new IOException("不支持此 XDGAME 数据版本：" + f.getName());
            return true;
        }
    }
    static XdGame inspect(File selected) throws IOException { return inspect(selected, false); }
    static XdGame inspect(File selected, boolean preview) throws IOException {
        String name = selected.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        boolean fromExe = lower.endsWith(".exe");
        if (!fromExe && !lower.endsWith(".bin")) return null;
        String base = name.substring(0, name.length() - 4);
        File folder = selected.getParentFile();
        Matcher match = Extract.PART.matcher(name);
        boolean multi = match.matches();
        String lead = multi ? match.group(1) : base;
        int digits = multi ? match.group(2).length() : 0;
        if (multi && fromExe && Integer.parseInt(match.group(2)) != 0) return null;
        File exe = fromExe ? selected : new File(folder, lead + number(digits, 0) + ".exe");
        File bin = fromExe ? new File(folder, lead + number(digits, 1) + ".bin") : selected;
        boolean xd = marked(bin);
        if (!xd && !(fromExe && lower.matches("game[0-9]+(?:\\.part0+)?\\.exe"))) return null;
        Index index = regular(exe) ? manifest(exe, preview) : null;
        if (index == null) {
            if (!xd) return null;
            throw new IOException("未找到可核对的 XDGAME 安装清单。请将 " + exe.getName() + " 和 "
                + bin.getName() + " 放在同一目录");
        }
        XdGame result = new XdGame(folder, lead, digits, index);
        if (!fromExe && result.parts.stream().noneMatch(p -> p.name.equalsIgnoreCase(name)))
            throw new IOException("选中的数据卷不在安装清单内");
        return result;
    }
    private static String number(int digits, int n) {
        return digits == 0 ? "" : String.format(Locale.ROOT, "%0" + digits + "d", n);
    }
    // Find byte bounds first, then stream the XML. Never materialize the EXE or entire XML as a String.
    private static Index manifest(File exe, boolean preview) throws IOException {
        String start = "<PackageManifest", end = "</PackageManifest>";
        try (RandomAccessFile in = new RandomAccessFile(exe, "r")) {
            if (in.length() < 2 || in.readUnsignedShort() != 0x4d5a) return null;
            in.seek(Math.max(0, in.length() - LIMIT));
            byte[] buf = new byte[65536];
            String rest = "";
            long begin = -1;
            for (int n; (n = in.read(buf)) > 0;) {
                String block = rest + new String(buf, 0, n, StandardCharsets.ISO_8859_1);
                long pos = in.getFilePointer() - block.length();
                int i = begin < 0 ? block.indexOf(start) : 0;
                if (i >= 0) {
                    if (begin < 0) begin = pos + i;
                    int j = block.indexOf(end, i);
                    String text = block.substring(i, j < 0 ? block.length() : j);
                    if (text.contains("<!") || text.contains("<?")) throw new IOException("不支持该 XDGAME 清单声明");
                    if (j >= 0) {
                        long stop = pos + j + end.length();
                        in.seek(begin);
                        InputStream bounded = new InputStream() {
                            public int read() throws IOException { return in.getFilePointer() < stop ? in.read() : -1; }
                            public int read(byte[] a, int off, int len) throws IOException {
                                long left = stop - in.getFilePointer();
                                return left <= 0 ? -1 : in.read(a, off, (int)Math.min(left, len));
                            }
                        };
                        Index index = new Index(preview);
                        try {
                            InputSource xml = new InputSource(new InputStreamReader(bounded, StandardCharsets.UTF_8));
                            SAXParserFactory.newInstance().newSAXParser().parse(xml, index);
                            return index;
                        } catch (Exception e) { throw new IOException("无法核对 XDGAME 安装清单", e); }
                    }
                }
                rest = block.substring(Math.max(0, block.length() - 24));
            }
            if (begin >= 0) throw new IOException("XDGAME 清单不完整");
            return null;
        }
    }
    private static String path(String value) throws IOException {
        String s = value.replace('\\', '/');
        Extract.safe(s);
        for (String part : s.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.endsWith(".") || part.endsWith(" ") || BAD.matcher(part).find())
                throw new IOException("XDGAME 清单中存在异常路径");
        return s;
    }
    private static final class Index extends DefaultHandler {
        final HashMap<String,String> fields = new HashMap<>();
        final HashMap<String,Long> files = new HashMap<>();
        final List<Part> parts = new ArrayList<>();
        final StringBuilder text = new StringBuilder();
        final boolean preview;
        String key = "", file, name, size, hash;
        int count, depth;
        long total;
        Index(boolean preview) { this.preview = preview; }
        public void startElement(String uri, String local, String tag, Attributes attrs) throws SAXException {
            if (tag.isEmpty()) tag = local;
            if (++depth > 12 || tag.length() > 64) throw new SAXException();
            key += "/" + tag;
            text.setLength(0);
            if (key.equals("/PackageManifest/Parts/ArchivePart")) name = size = hash = null;
            if (key.equals("/PackageManifest/Files/PackageFile")) file = null;
        }
        public void characters(char[] chars, int offset, int len) throws SAXException {
            if (text.length() + len > 65536) throw new SAXException();
            text.append(chars, offset, len);
        }
        public void endElement(String uri, String local, String tag) throws SAXException {
            if (tag.isEmpty()) tag = local;
            String value = text.toString().trim();
            switch (key) {
            case "/PackageManifest/Parts/ArchivePart/Name": name = value; break;
            case "/PackageManifest/Parts/ArchivePart/Size": size = value; break;
            case "/PackageManifest/Parts/ArchivePart/Md5": hash = value; break;
            case "/PackageManifest/Parts/ArchivePart":
                if (parts.size() >= 999 || name == null || hash == null || size == null) throw new SAXException();
                parts.add(new Part(name, size, hash));
                break;
            case "/PackageManifest/Files/PackageFile/Path": file = value; break;
            case "/PackageManifest/Files/PackageFile/Size":
                long n = Long.parseLong(value);
                if (file == null || n < 0 || n > Long.MAX_VALUE - total || ++count > 400000) throw new SAXException();
                if (!preview) try {
                    if (files.put(path(file), n) != null) throw new SAXException();
                } catch (IOException e) { throw new SAXException(e); }
                total += n;
                file = null;
                break;
            default:
                if (depth == 2) fields.put(tag, value);
            }
            key = key.substring(0, key.lastIndexOf('/'));
            depth--;
            text.setLength(0);
        }
        String get(String key) { return fields.getOrDefault(key, ""); }
    }
    private XdGame(File folder, String lead, int digits, Index index) throws IOException {
        parts = index.parts;
        sizes = index.files;
        count = index.count;
        if (parts.isEmpty() || (digits == 0 && parts.size() != 1) || !index.get("ArchiveFormat").equalsIgnoreCase("rar")
            || !index.get("ArchiveRoot").isEmpty() || !index.get("FormatVersion").equals("2"))
            throw new IOException("不支持此 XDGAME 安装包类型，目前支持 RAR5 绿色包（清单版本 2）");
        try { installed = Long.parseLong(index.get("InstalledBytes")); }
        catch (NumberFormatException e) { throw new IOException("无法核对 XDGAME 安装大小", e); }
        directory = path(index.get("DirectoryName"));
        executable = path(index.get("Executable"));
        if (directory.contains("/") || directory.startsWith(".") || directory.length() > 100
            || !executable.toLowerCase(Locale.ROOT).endsWith(".exe") || (!index.preview && !sizes.containsKey(executable))
            || installed <= 0 || index.total != installed)
            throw new IOException("XDGAME 目录、主程序或清单大小异常");
        long bytes = 0;
        StringBuilder hashes = new StringBuilder();
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            String expected = lead + number(digits, i+1) + ".bin";
            if (!expected.equalsIgnoreCase(part.name) || !part.hash.matches("[a-f0-9]{32}")
                || part.size < 16 || part.size > Long.MAX_VALUE - bytes)
                throw new IOException("XDGAME 分卷顺序、名称或校验信息异常：" + expected);
            part.source = new File(folder, expected);
            if (part.source.length() != part.size || !marked(part.source)) missing.add(expected);
            bytes += part.size;
            hashes.append(part.hash);
        }
        if (!missing.isEmpty()) throw new IOException("数据卷缺失、大小或文件头不符：\n" + String.join("\n", missing));
        data = parts.get(0).source;
        packed = bytes;
        md5 = hashes.toString();
    }
    // The original MD5 includes the custom signature and any end padding.
    private boolean transfer(Extract task, Part part, File dest, long done, byte[] buf) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        try (DataInputStream in = new DataInputStream(new FileInputStream(part.source));
             RandomAccessFile out = dest == null ? null : new RandomAccessFile(dest, "rw")) {
            byte[] header = new byte[8];
            in.readFully(header);
            if (!Arrays.equals(header, MAGIC)) throw new IOException("数据头已变化：" + part.name);
            digest.update(header);
            if (out != null) out.write(RAR5);
            for (long copied = 8; copied < part.size;) {
                task.check();
                int n = in.read(buf, 0, (int)Math.min(buf.length, part.size - copied));
                if (n <= 0) throw new IOException("数据文件不完整：" + part.name);
                digest.update(buf, 0, n);
                if (out != null) out.write(buf, 0, n);
                copied += n;
                task.percent = (int)((done + copied) * 100.0 / packed);
            }
            if (in.read() != -1) throw new IOException("数据大小已变化：" + part.name);
            if (out != null && part != parts.get(parts.size()-1)) trimPadding(out, buf);
        }
        task.check();
        StringBuilder actual = new StringBuilder();
        for (byte b : digest.digest()) actual.append(String.format(Locale.ROOT, "%02x", b & 255));
        return part.hash.equals(actual.toString());
    }
    // Some 4 GiB volumes have zero fill after the CRC-protected RAR5 'next volume' marker.
    private static void trimPadding(RandomAccessFile out, byte[] buf) throws IOException {
        int n = (int)Math.min(buf.length, out.length());
        out.seek(out.length()-n);
        out.readFully(buf, 0, n);
        int end = n;
        while (end > 0 && buf[end-1] == 0) end--;
        if (end < NEXT.length || end == n) return;
        for (int i = 0; i < NEXT.length; i++) if (buf[end-NEXT.length+i] != NEXT[i]) return;
        out.setLength(out.length() - n + end);
    }
    void checkVolumes(Extract task, byte[] buf) throws Exception {
        long done = 0;
        List<String> bad = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            task.phase = "校验分卷 " + (i+1) + "/" + parts.size();
            if (!transfer(task, p, null, done, buf)) bad.add(p.name);
            done += p.size;
        }
        if (!bad.isEmpty()) throw new IOException("以下分卷 MD5 与清单不符，未安装。请重新获取：\n" + String.join("\n", bad));
    }
    File prepare(Extract task, List<File> temps) throws Exception {
        byte[] buf = new byte[1024 * 1024];
        if (parts.size() > 1) checkVolumes(task, buf);
        if (task.cache.getUsableSpace() - Extract.RESERVE < packed
            || task.parent.getUsableSpace() - Extract.RESERVE - packed < installed)
            throw new IOException("空间不足：需临时副本 " + Extract.units(packed) + "、安装空间 "
                + Extract.units(installed) + "，另预留 384 MiB");
        String prefix = Extract.TEMP_PREFIX + UUID.randomUUID();
        long done = 0;
        task.percent = 0;
        for (int i = 0; i < parts.size(); i++) {
            task.check();
            Part p = parts.get(i);
            task.phase = parts.size() == 1 ? "校验原包 · 准备安装" : "准备分卷 " + (i+1) + "/" + parts.size();
            String suffix = parts.size() > 1 ? ".part" + number(3,i+1) : "";
            File temp = new File(task.cache, prefix + suffix + ".rar");
            if (!temp.createNewFile()) throw new IOException("无法准备临时归档");
            temps.add(temp);
            if (!transfer(task, p, temp, done, buf)) throw new IOException(p.name + " 的 MD5 与安装清单不符，请检查下载是否完整");
            done += p.size;
        }
        task.percent = -1;
        return temps.get(0);
    }
    void verify(Extract task) throws IOException {
        if (task.written != installed || task.files != sizes.size()) throw new IOException("安装文件总数或大小与清单不符");
        for (Map.Entry<String, Long> entry : sizes.entrySet()) {
            task.check();
            File f = new File(task.partial, entry.getKey());
            if (!regular(f) || f.length() != entry.getValue()) throw new IOException("安装文件不符：" + entry.getKey());
        }
        File main = new File(task.partial, executable);
        task.launch.remove(main);
        task.launch.add(0, main);
    }
}
