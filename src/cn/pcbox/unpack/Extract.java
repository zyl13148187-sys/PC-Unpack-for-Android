package cn.pcbox.unpack;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.CRC32;

/** Plain Java driver for Android native console tools. Never start a shell or the selected EXE. */
public final class Extract {
    static final long RESERVE = 384L << 20;
    final File libs, cache, src, parent;
    final int threads;
    volatile Process running;
    volatile boolean stopped;
    /** User-supplied password for this task only; kept in memory and never logged. */
    volatile String password = "";
    volatile String phase = "等待", engine = "自动", detail = "";
    volatile int percent = -1;
    volatile long total, started, finished;
    File result, partial;
    /** Optional assistant-created "未完成" directory to continue instead of starting from zero. */
    File resumeDir;
    int entries, files;
    long written;
    final ArrayList<File> launch = new ArrayList<>();
    static final class ArchiveFile {
        final String path;
        long size;
        String crc = "";
        boolean folder;
        ArchiveFile(String p) {
            path = p;
        }
    }
    private Map<String, ArchiveFile> archiveFiles;
    private ArchiveFile currentFile;
    private boolean listingFiles, duplicateFile;
    long reusedFiles, reusedBytes;
    public Extract(File libs, File cache, File src, File parent, int threads) {
        this.libs = libs;
        this.cache = cache;
        this.src = src;
        this.parent = parent;
        this.threads = threads;
    }
    static String units(long n) {
        if (n < 1024)
            return n + " B";
        double d = n;
        int i = 0;
        while (d >= 1024 && i < 4) {
            i++;
            d /= 1024;
        }
        return String.format(
            Locale.ROOT, "%.1f %s", d, new String[] {"B", "KiB", "MiB", "GiB", "TiB"}[i]);
    }
    static String stem(String name) {
        String s = name.replaceFirst("(?i)(?:\\.part0*1\\.rar|\\.(?:zip|7z)\\.001|\\.[^.]+)$", "")
                       .replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|]", "_")
                       .trim();
        if (s.length() > 60)
            s = s.substring(0, 60);
        return s.isEmpty() || s.startsWith(".") ? "PC Game" : s;
    }
    static void safe(String path) throws IOException {
        String s = path.replace('\\', '/');
        if (s.isEmpty() || s.startsWith("/") || s.indexOf(':') >= 0 || s.contains("\u0000")
            || s.split("/", -1).length > 100)
            throw new IOException("发现不安全的文件路径，已停止");
        for (String p : s.split("/"))
            if (p.trim().equals(".."))
                throw new IOException("归档包含越界路径，已停止");
    }
    void check() throws IOException {
        if (stopped)
            throw new InterruptedIOException("任务已取消");
    }
    void cancel() {
        stopped = true;
        Process p = running;
        if (p != null)
            p.destroyForcibly();
    }
    interface Line {
        void accept(String text) throws IOException;
    }
    /** Raised when the archive needs a password (or the supplied one was wrong). */
    static final class NeedPassword extends IOException {
        NeedPassword(String m) {
            super(m);
        }
    }
    /** Clears per-attempt state so the same task can run again after the password is entered. */
    void reset() {
        stopped = false;
        installed = false;
        running = null;
        faults.clear();
        entries = files = 0;
        total = written = started = finished = 0;
        percent = -1;
        type = "";
        body = false;
        detail = "";
        phase = "等待";
        engine = "自动";
        result = null;
        partial = null;
        archiveFiles = null;
        currentFile = null;
        listingFiles = false;
        duplicateFile = false;
        reusedFiles = reusedBytes = 0;
        launch.clear();
    }
    static boolean canResumeName(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.matches(".*\\.(rar|7z|zip|001)$") || n.matches(".*\\.part[0-9]+\\.(exe|rar|7z|zip)$");
    }
    /** Most recently preserved unfinished directory for this exact source name. */
    static File findUnfinished(File source, File parent) {
        if (source == null || parent == null || !canResumeName(source.getName())) return null;
        String prefix = "未完成-" + stem(source.getName()) + "-";
        File[] candidates = parent.listFiles(f -> f.isDirectory()
                && !Files.isSymbolicLink(f.toPath()) && f.getName().startsWith(prefix));
        if (candidates == null) return null;
        File best = null;
        for (File f : candidates)
            if (best == null || f.lastModified() > best.lastModified()) best = f;
        return best;
    }
    private boolean validateResumeDir() throws IOException {
        if (resumeDir == null) return false;
        if (!resumeDir.isDirectory() || Files.isSymbolicLink(resumeDir.toPath()))
            throw new IOException("续解目录不可用，请重新选择原包");
        if (resumeDir.getParentFile() == null
            || !resumeDir.getParentFile().getCanonicalFile().equals(parent.getCanonicalFile())
            || !resumeDir.getName().startsWith("未完成-" + stem(src.getName()) + "-"))
            throw new IOException("续解目录与当前安装包不匹配");
        return true;
    }
    /** Adds the engine-specific password argument without touching the user's own arguments. */
    String[] pw(String[] cmd) {
        if (password == null || password.isEmpty())
            return cmd;
        ArrayList<String> out = new ArrayList<>(Arrays.asList(cmd));
        if (engine.startsWith("7-Zip"))
            out.add(1, "-p" + password);
        else if (engine.equals("Inno Setup")) {
            out.add(1, "-P");
            out.add(2, password);
        } else
            out.add(1, "-p" + password);
        return out.toArray(new String[0]);
    }
    String binary(String name) {
        return new File(libs, "lib" + name + ".so").getAbsolutePath();
    }
    static final Pattern PCT = Pattern.compile("^\\s*(\\d{1,3})%");
    // Progress can continue for thousands of entries after a failed non-solid member.
    // Save the first engine errors separately from the bounded, rolling progress tail.
    private final ArrayList<String> faults = new ArrayList<>();
    private void captureFault(String line) {
        if (faults.size() >= 3) return;
        int k = line.indexOf("ERROR:");
        if (k < 0 && line.startsWith("Error:")) k = 0;
        if (k < 0) return;
        String error = line.substring(k).trim();
        if (error.length() > 380) error = error.substring(0, 80) + "…" + error.substring(error.length() - 285);
        if (!faults.contains(error)) faults.add(error);
    }
    int run(Line parse, String... args) throws IOException, InterruptedException {
        faults.clear();
        check();
        ProcessBuilder b = new ProcessBuilder(args).redirectErrorStream(true).directory(cache);
        b.environment().put("LD_LIBRARY_PATH", libs.getAbsolutePath());
        b.environment().put("TMPDIR", cache.getAbsolutePath());
        b.environment().put("LC_ALL", "C.UTF-8");
        Process p = b.start();
        running = p;
        StringBuilder tail = new StringBuilder();
        try {
            check();
            p.getOutputStream().close();
            try (Reader rd =
                     new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"), 65536)) {
                char[] chunk = new char[16384];
                StringBuilder line = new StringBuilder();
                int n;
                while ((n = rd.read(chunk)) != -1) {
                    check();
                    for (int i = 0; i < n; i++) {
                        char c = chunk[i];
                        if (c == '\n' || c == '\r' || c == '\b') {
                            if (line.length() != 0) {
                                String s = line.toString();
                                captureFault(s);
                                line.setLength(0);
                                if (parse != null)
                                    parse.accept(s);
                                else
                                    progress(s);
                                if (!s.trim().isEmpty()) {
                                    tail.append(s).append('\n');
                                    if (tail.length() > 2048)
                                        tail.delete(0, tail.length() - 2048);
                                }
                            }
                        } else {
                            if (line.length() > 65536)
                                throw new IOException("清单包含过长的行");
                            line.append(c);
                            if (c == '%' && parse == null && line.length() < 10)
                                progress(line.toString());
                        }
                    }
                }
                if (line.length() != 0) {
                    if (parse != null)
                        parse.accept(line.toString());
                    else
                        progress(line.toString());
                    captureFault(line.toString());
                    tail.append(line);
                }
            }
            int rc = p.waitFor();
            check();
            detail = tail.toString().trim();
            return rc;
        } finally {
            if (p.isAlive())
                p.destroyForcibly();
            running = null;
        }
    }
    void progress(String s) {
        Matcher m = PCT.matcher(s);
        if (m.find())
            percent = Math.min(99, Integer.parseInt(m.group(1)));
    }
    String type = "";
    boolean body;
    void add(long n) throws IOException {
        if (n < 0 || n > Long.MAX_VALUE - total)
            throw new IOException("文件大小异常");
        total += n;
    }
    void entry(String name) throws IOException {
        safe(name);
        if (++entries > 1500000)
            throw new IOException("文件数量超出首版上限");
    }
    void finishFile() {
        if (!listingFiles || currentFile == null) return;
        ArchiveFile f = currentFile;
        currentFile = null;
        if (f.folder) return;
        if (archiveFiles.put(f.path, f) != null) duplicateFile = true;
    }
    void sevenLine(String s) throws IOException {
        if (s.equals("----------")) {
            body = true;
            return;
        }
        if (!body) {
            if (s.startsWith("Type = "))
                type = s.substring(7).trim().toLowerCase(Locale.ROOT);
            return;
        }
        if (s.startsWith("Path = ")) {
            finishFile();
            String p = s.substring(7);
            entry(p);
            if (listingFiles) currentFile = new ArchiveFile(p.replace('\\', '/'));
        }
        if (s.startsWith("Size = ") && !s.substring(7).trim().isEmpty()) {
            long n = Long.parseLong(s.substring(7).trim());
            add(n);
            if (listingFiles && currentFile != null) currentFile.size = n;
        }
        if (s.startsWith("CRC = ") && listingFiles && currentFile != null)
            currentFile.crc = s.substring(6).trim();
        if (s.startsWith("Folder = ") && listingFiles && currentFile != null)
            currentFile.folder = s.substring(9).trim().equals("+");
        if (s.equals("Encrypted = +")) {
            if (password == null || password.isEmpty())
                throw new NeedPassword("这个安装包已加密，需要输入密码后重试");
            return;
        }
        // RAR5 prints these keys, with an empty value, for ordinary files too.
        if (linkValue(s,"Symbolic Link = ") || linkValue(s,"Hard Link = ")
            || linkValue(s,"Reparse Point = ") || linkValue(s,"Copy Link = ")
            || (s.startsWith("Attributes = ") && s.indexOf(" l") >= 0
                && s.matches("Attributes = .*\\bl[rwx-]{9}.*")))
            throw new IOException("包含链接，已停止以保护其它目录");
        if (s.isEmpty()) finishFile();
    }
    static final Pattern SIZE =
        Pattern.compile("\\(([0-9.]+)\\s*([KMGT]?)i?B\\)", Pattern.CASE_INSENSITIVE);
    void innoLine(String s) throws IOException {
        int a = s.indexOf('"'), z = s.lastIndexOf('"');
        if (a < 0 || z <= a || !s.trim().startsWith("-"))
            return;
        entry(s.substring(a + 1, z));
        Matcher m = SIZE.matcher(s.substring(z + 1));
        if (m.find()) {
            int pow = " KMGT".indexOf(m.group(2).toUpperCase(Locale.ROOT));
            add((long) (Double.parseDouble(m.group(1)) * Math.pow(1024, Math.max(0, pow))));
        }
    }
    static final Pattern ARC = Pattern.compile("([0-9]+) files?,\\s*([0-9]+) bytes?");
    static final Pattern ARC_ITEM = Pattern.compile("^\\s*\\S+\\s+\\S+\\s+(?:[0-9]+|-dir-)([ *])(.+)$");
    void arcLine(String s) throws IOException {
        Matcher m = ARC.matcher(s);
        if (m.lookingAt()) {
            int count = Integer.parseInt(m.group(1));
            if (count != entries)
                throw new IOException("无法完整检查 FreeArc 路径，未提取");
            total = Long.parseLong(m.group(2));
            body = true;
            return;
        }
        Matcher item = ARC_ITEM.matcher(s);
        if (item.matches()) {
            if (item.group(1).equals("*")) {
                if (password == null || password.isEmpty())
                    throw new NeedPassword("这个 FreeArc 数据包已加密，需要输入密码后重试");
                return;
            }
            entry(item.group(2));
        }
    }
    private String crcOf(File f) throws Exception {
        CRC32 crc = new CRC32();
        byte[] buf = new byte[1024 * 1024];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                check();
                crc.update(buf, 0, n);
            }
        }
        return String.format(Locale.ROOT, "%08X", crc.getValue());
    }
    private static void scanExisting(Path root, File dir, Map<String, File> out) throws IOException {
        File[] kids = dir.listFiles();
        if (kids == null) throw new IOException("无法读取续解目录");
        for (File f : kids) {
            Path p = f.toPath();
            if (Files.isSymbolicLink(p)) throw new IOException("续解目录包含链接，已停止");
            if (f.isDirectory()) scanExisting(root, p.toFile(), out);
            else if (f.isFile()) {
                String rel = root.relativize(p).toString().replace(File.separatorChar, '/');
                safe(rel);
                out.put(rel, f);
            } else {
                throw new IOException("续解目录包含无法识别的文件：" + f.getName());
            }
        }
    }
    private long prepareResume() throws Exception {
        if (!validateResumeDir()) throw new IOException("没有续解目录");
        if (duplicateFile) throw new IOException("压缩包包含重复路径，不能安全续解");
        if (archiveFiles == null || archiveFiles.isEmpty())
            throw new IOException("无法列出压缩包文件，不能续解");
        Map<String, File> existing = new HashMap<>();
        scanExisting(resumeDir.toPath(), resumeDir, existing);
        // A file cannot also be used as a directory by a later entry.
        for (String path : archiveFiles.keySet()) {
            int slash = path.indexOf('/');
            while (slash > 0) {
                String ancestor = path.substring(0, slash);
                if (existing.containsKey(ancestor))
                    throw new IOException("续解目录与压缩包路径冲突：" + ancestor);
                slash = path.indexOf('/', slash + 1);
            }
            File occupied = new File(resumeDir, path);
            if (occupied.isDirectory())
                throw new IOException("续解目录与压缩包路径冲突：" + path);
        }
        ArrayList<ArchiveFile> candidates = new ArrayList<>();
        long candidateBytes = 0;
        for (ArchiveFile f : archiveFiles.values()) {
            if (f.folder) continue;
            File old = existing.get(f.path);
            if (old != null && old.isFile() && old.length() == f.size
                && f.crc.matches("[0-9A-Fa-f]{8}")) {
                candidates.add(f);
                candidateBytes += f.size;
            }
        }
        Set<String> reusable = new HashSet<>();
        long checked = 0;
        for (int i = 0; i < candidates.size(); i++) {
            check();
            ArchiveFile f = candidates.get(i);
            File old = existing.get(f.path);
            phase = "校验已解出文件 " + (i + 1) + "/" + candidates.size();
            percent = candidateBytes > 0 ? (int)Math.min(99, checked * 100 / candidateBytes) : -1;
            if (crcOf(old).equalsIgnoreCase(f.crc)) {
                reusable.add(f.path);
                reusedFiles++;
                reusedBytes += f.size;
            }
            checked += f.size;
        }
        long missing = 0, reclaim = 0;
        for (ArchiveFile f : archiveFiles.values()) {
            if (f.folder || reusable.contains(f.path)) continue;
            missing += f.size;
            File old = existing.get(f.path);
            if (old != null) reclaim += old.length();
        }
        if (parent.getUsableSpace() - RESERVE + reclaim < missing)
            throw new IOException("续解空间不足：仍需 " + units(missing) + "，请释放空间后重试");
        // Only archive entries that failed verification are removed; the reusable files stay.
        for (ArchiveFile f : archiveFiles.values()) {
            if (f.folder || reusable.contains(f.path)) continue;
            File old = existing.get(f.path);
            if (old != null) Files.delete(old.toPath());
        }
        if (parent.getUsableSpace() - RESERVE < missing)
            throw new IOException("续解空间不足，请释放空间后重试");
        phase = "准备续解";
        percent = -1;
        return missing;
    }
    private void verifyResumed(File root) throws IOException {
        for (ArchiveFile f : archiveFiles.values()) {
            if (f.folder) continue;
            File out = new File(root, f.path);
            if (!out.isFile() || Files.isSymbolicLink(out.toPath()) || out.length() != f.size)
                throw new IOException("续解后文件不完整：" + f.path);
        }
    }
    private IOException withSourceAdvice(IOException why) throws IOException {
        if (why instanceof NeedPassword) return why;
        String extra = SourceCheck.redownloadList(this, src);
        return extra.isEmpty() ? why : new IOException(why.getMessage() + "\n" + extra);
    }
    IOException problem() {
        String pinned = String.join("\n", faults);
        String low = (pinned + "\n" + detail).toLowerCase(Locale.ROOT);
        boolean blank = password == null || password.isEmpty();
        if (low.contains("wrong password") || low.contains("password is incorrect")
            || low.contains("incorrect password"))
            return new NeedPassword(blank ? "这个安装包已加密，需要输入密码" : "密码不正确，请重新输入密码");
        if (low.contains("enter password") || low.contains("password required"))
            return new NeedPassword(blank ? "这个安装包已加密，需要输入密码" : "无法用这个密码打开，请检查密码");
        String why = low.contains("data error") || low.contains("crc failed") || low.contains("crc error")
            ? "数据校验失败，部分文件不完整。请从可靠来源重新获取对应文件或原包。"
            : low.contains("permission denied") || low.contains("access is denied")
            ? "无法访问文件，请检查目录权限或改用其他输出位置"
            : low.contains("space left")      ? "空间不足"
            : low.contains("volume") || low.contains("end of archive") || low.contains("slice")
            ? "请检查分卷是否齐全、压缩包是否完整"
            : engine.equals("FreeArc") ? "FreeArc 提取失败，可能含 SREP、LOLZ 等外部算法，请用原安装器"
                                       : "无法完整读取归档，请检查格式或文件是否损坏";
        if (!pinned.isEmpty()) return new IOException(why + "\n" + pinned);
        return new IOException(
            why + (detail.isEmpty() ? "" : "\n" + detail.substring(Math.max(0, detail.length() - 280))));
    }
    boolean arc(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            if (r.length() < 8)
                return false;
            byte[] b = new byte[(int) Math.min(4096, r.length())];
            r.seek(r.length() - b.length);
            r.readFully(b);
            for (int i = b.length - 4; i >= 0; i--)
                if (b[i] == 'A' && b[i + 1] == 'r' && b[i + 2] == 'C' && b[i + 3] == 1)
                    return true;
            return false;
        }
    }
    static void requireFirst(String name) throws IOException {
        Matcher m = Pattern.compile("(?i).*\\.part(\\d+)\\.rar$").matcher(name);
        if ((m.matches() && !m.group(1).matches("0*1")) || name.matches("(?i).*\\.r\\d{2}$")
            || name.matches(".*\\.\\d{3}$") && !name.endsWith(".001"))
            throw new IOException("请选择首卷：.part1.rar、.rar 或 .001，其他分卷放在同一文件夹");
    }
    static boolean linkValue(String s, String field) {
        return s.startsWith(field) && s.length() > field.length();
    }
    static final Pattern PART = Pattern.compile("(?i)^(.+\\.part)([0-9]{1,7})\\.(exe|bin)$");
    static boolean rar(File f) throws IOException {
        if (!f.isFile() || !f.canRead() || f.length()<8 || Files.isSymbolicLink(f.toPath())) return false;
        try (DataInputStream stream=new DataInputStream(new BufferedInputStream(new FileInputStream(f),32))) {
            if (stream.readInt()!=0x52617221 || stream.readUnsignedShort()!=0x1a07) return false;
            int version=stream.readUnsignedByte();
            return version==0 || (version==1 && stream.readUnsignedByte()==0);
        }
    }
    static File rarEntry(File selected) throws IOException {
        Matcher m=PART.matcher(selected.getName());
        if (!m.matches()) return null;
        boolean launcher=m.group(3).equalsIgnoreCase("exe");
        int index=Integer.parseInt(m.group(2));
        if (launcher ? index!=0 : (index==0 || !rar(selected))) return null;
        if (index==1) return selected;
        File folder=selected.getParentFile();
        String lead=m.group(1);
        String expected=lead+m.group(2).substring(1).replaceAll("[0-9]","0")+"1.bin";
        File first=new File(folder,expected);
        if (rar(first)) return first;
        File[] matches=folder.listFiles(f->{
            Matcher item=PART.matcher(f.getName());
            return item.matches() && item.group(1).equalsIgnoreCase(lead)
                    && item.group(3).equalsIgnoreCase("bin") && Integer.parseInt(item.group(2))==1;
        });
        if(matches!=null && matches.length==1 && rar(matches[0]))return matches[0];
        if (launcher) return null; // A real standalone SFX may have a part0 name.
        throw new IOException("缺少可用的 RAR 首卷，请把 "+expected+" 和后续分卷放在同一目录");
    }
    boolean installed;
    String expectedMd5, expectedDir;
    static final String TEMP_PREFIX = "pcbox-xdg-";
    void execute() throws Exception {
        check();
        if (!src.isFile() || !src.canRead())
            throw new IOException("无法读取源文件，请重新选择");
        if (!parent.isDirectory() && !parent.mkdirs())
            throw new IOException("无法创建目标目录，检查文件访问权限");
        phase = "识别格式 · 检查清单";
        XdGame xd = XdGame.inspect(src);
        if (expectedMd5 != null && (xd == null || !expectedMd5.equalsIgnoreCase(xd.md5)
            || !xd.directory.equals(expectedDir)))
            throw new IOException("队列中的安装包已改变，请重新选择");
        if (xd == null) {
            File first = rarEntry(src);
            extract(first == null ? src : first, first, null);
            return;
        }
        engine = "XDGAME · RAR5";
        List<File> temps = new ArrayList<>();
        try {
            File first = xd.prepare(this, temps);
            phase = "检查安装路径";
            extract(first, null, xd);
        } finally {
            // Only files created by this attempt, never the original BINs.
            for (File temp : temps) temp.delete();
        }
    }
    private void extract(File input, File first, XdGame xd) throws Exception {
        String name = input.getName().toLowerCase(Locale.ROOT);
        requireFirst(name);
        String in = input.getAbsolutePath();
        String[] cmd;
        boolean resuming = xd == null && resumeDir != null;
        if (first == null && (name.endsWith(".bin") || name.endsWith(".arc")) && arc(src)) {
            if (resuming)
                throw new IOException("当前安装包格式暂不支持续解，请重新选择并全部解压");
            engine = "FreeArc";
            if (run(this::arcLine,
                    pw(new String[] {binary("unarc"), "l", "-cfg-", "--noarcext", "--", in}))
                    != 0
                || !body || entries < 1 || entries > 1500000)
                throw problem();
            cmd = new String[] {
                binary("unarc"), "x", "-cfg-", "--noarcext", "-o-", "-ld2048m", "-dp@", "--", in};
        } else if (name.endsWith(".exe")
            && run(s -> {}, binary("innoextract"), "--data-version", "--color=0", in) == 0) {
            if (resuming)
                throw new IOException("当前安装包格式暂不支持续解，请重新选择并全部解压");
            engine = "Inno Setup";
            File[] bins = src.getParentFile().listFiles(
                f -> f.getName().toLowerCase(Locale.ROOT).matches("(?:setup|data|fg)[-_ ]?0*1.*\\.bin"));
            if (bins != null)
                for (File f : bins)
                    if (f.isFile() && arc(f))
                        throw new IOException("发现独立 FreeArc 数据包，请直接选择 " + f.getName()
                            + "。单独提取 EXE 可能只有安装界面。");
            if (run(this::innoLine,
                    pw(new String[] {binary("innoextract"), "--list", "--list-sizes", "--exclude-temp",
                        "-q", "--color=0", in}))
                    != 0
                || entries == 0)
                throw problem();
            cmd = new String[] {binary("innoextract"), "--extract", "--exclude-temp", "--progress",
                "--color=0", "-d", "@", in};
        } else {
            if (xd == null) engine = "7-Zip";
            if (resuming) {
                validateResumeDir();
                archiveFiles = new LinkedHashMap<>();
                duplicateFile = false;
                listingFiles = true;
            }
            int listCode = run(this::sevenLine,
                    pw(new String[] {binary("7zz"), "l", "-slt", "-bsp0", "-sccUTF-8", "-spd", "--", in}));
            finishFile();
            listingFiles = false;
            if (listCode != 0) throw withSourceAdvice(problem());
            if (xd != null && (!"rar5".equals(type) || total != xd.installed))
                throw new IOException("XDGAME 数据格式或解压大小与安装清单不符");
            if (!Arrays
                    .asList("7z", "zip", "rar", "rar5", "iso", "udf", "nsis", "cab", "tar", "wim", "gzip",
                        "bzip2", "xz", "zstd", "lzma", "arj", "chm", "compound", "msi")
                    .contains(type)
                || entries == 0)
                throw new IOException("不是可直接解包的安装器（" + type
                    + "）。普通 EXE 请在盖世游戏或 DroidDeck 容器中安装。");
            if (xd == null) engine = "7-Zip · " + type.toUpperCase(Locale.ROOT);
            if (resuming) engine += " · 续解";
            cmd = new String[] {binary("7zz"), "x", "-mmt=" + threads, "-bsp1", "-bso0", "-bse2",
                "-sccUTF-8", "-spd", "-aos", "-y", "-o@", "--", in};
        }
        check();
        if (resuming) {
            started = System.currentTimeMillis();
            prepareResume();
        } else if (parent.getUsableSpace() - RESERVE < total) {
            throw new IOException("空间不足，预计解包需要 " + units(total) + "，另需预留 384 MiB");
        }
        String base = first == null ? stem(src.getName()) : stem(first.getName().replaceFirst("(?i)\\.part0*1\\.bin$", ".rar"));
        partial = resuming ? resumeDir : new File(parent, ".pcbox-" + UUID.randomUUID() + ".partial");
        if (!resuming && !partial.mkdir())
            throw new IOException("无法创建临时目录，请更换位置");
        for (int i = 1; i < cmd.length - 1; i++)
            if (cmd[i].endsWith("@"))
                cmd[i] = cmd[i].substring(0, cmd[i].length() - 1) + partial.getAbsolutePath();
        phase = xd == null ? (resuming ? "正在续解" : "正在解包") : "正在安装 · 解压与校验";
        if (!resuming) started = System.currentTimeMillis();
        int code = run(null, pw(cmd));
        if (code != 0)
            throw withSourceAdvice(problem());
        if (engine.equals("Inno Setup") && detail.toLowerCase(Locale.ROOT).contains("skipping encrypted"))
            throw new IOException("存在未提取的加密文件");
        check();
        if (resuming) verifyResumed(partial);
        phase = "检查文件与启动入口";
        scan(partial, 0);
        if (files == 0)
            throw new IOException("没有提取到文件");
        launch.sort((a, b) -> Integer.compare(score(b), score(a)));
        check();
        if (xd != null) {
            phase = "核对安装文件";
            xd.verify(this);
            base = xd.directory;
            check();
        }
        File dest = new File(parent, base);
        int suffix = 2;
        while (dest.exists()) dest = new File(parent, base + " (" + suffix++ + ")");
        Files.move(partial.toPath(), dest.toPath());
        result = dest;
        finished = System.currentTimeMillis();
        percent = 100;
        installed = xd != null;
        phase = installed ? "安装完成" : "提取完成";
    }
    static int score(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        int s = (int) Math.min(60, f.length() / 1048576);
        if (n.contains("shipping") || n.contains("win64") || n.contains("game"))
            s += 45;
        if (n.contains("launcher"))
            s += 15;
        if (n.contains("crash") || n.contains("helper") || n.contains("report") || n.contains("update"))
            s -= 80;
        return s;
    }
    void scan(File f, int depth) throws IOException {
        check();
        if (depth > 100 || Files.isSymbolicLink(f.toPath()))
            throw new IOException("目录过深或包含链接，结果未发布");
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids == null)
                throw new IOException("无法核对输出目录");
            for (File k : kids) scan(k, depth + 1);
        } else if (f.isFile()) {
            files++;
            written += f.length();
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (n.endsWith(".exe")
                && !n.matches(
                    "(unins.*|uninstall.*|setup.*|dxsetup|vc_redist.*|vcredist.*|redist.*)\\.exe")) {
                if (launch.size() < 500)
                    launch.add(f);
            }
        }
    }
    String candidate(int i) {
        return new File(result, partial.toPath().relativize(launch.get(i).toPath()).toString())
            .getAbsolutePath();
    }
    String stats() {
        if (started == 0)
            return entries == 0 ? "正在检查安装包" : entries + " 项  ·  " + units(total);
        long secs =
            Math.max(1, ((finished == 0 ? System.currentTimeMillis() : finished) - started) / 1000);
        if (finished != 0)
            return files + " 个文件  ·  " + units(written) + "  ·  " + secs + " 秒";
        String out = "已用 " + secs + " 秒";
        if (percent > 0 && total > 0) {
            long b = (long) (total * (percent / 100.0));
            out += "  ·  约 " + units(b / secs) + "/s  ·  余 " + secs * (100 - percent) / percent + " 秒";
        } else if (total > 0)
            out += "  ·  预计 " + units(total);
        return out;
    }
}
