# PC-Unpack for Android (PC 解包大师) 0.1.8

[English](#english) | [中文](#中文)

---

## English

Standalone offline **Android ARM64** extractor (Android 11+) that extracts PC game archives and installers into visible shared internal storage folders—ready to be imported into Winlator-style containers (e.g., GameHub / 盖世游戏, DroidDeck).

- **No Root, No Wine, No Termux, No BFE required.**
- **Offline & Read-only source:** Does not execute user-selected PC `.exe` binaries, install scripts, or external links.
- Not an official release of GameHub (盖世游戏), DroidDeck, or BFE.

### Highlights & Recent Changes

- **0.1.8 — UI refresh:** The primary action now sits in a fixed bottom bar and changes label with state (pick file, start, add next package, enqueue). Buttons get ripple feedback; the speed selector drops thread numbers and gains screen-reader labels; Recent Tasks shows the latest 3 entries with a "show all" toggle; the top button becomes "Change file" once a package is selected.
- **0.1.7 — Resume interrupted extraction:** For unencrypted 7-Zip / RAR / ZIP archives, re-selecting the same archive/first volume when an incomplete (`未完成-`) output folder exists lets you verify existing files by CRC: intact files are reused and only missing/corrupted files are re-extracted. (Half-written files are not stitched block-by-block; encrypted resume is untested; Inno, FreeArc, and XDGAME resume are not yet supported.)
- **0.1.7 — Missing/corrupt volume detection:** After an extraction failure, reads small MD5/SFV checksum manifests in the source directory (e.g., `点我校验文件完整性.bat`, `.md5`, `.sfv`) to identify which specific volume(s) need to be re-downloaded. Source files are read-only and never modified.
- **0.1.6 — XDGAME multi-volume RAR5 packages:** Supports `part00.exe` + `part01.bin` … sets placed in the same directory. Checks missing volumes, sizes, and full MD5 before writing; strips post-EOF zero padding only on a private working copy.
- **0.1.5 — XDGAME single-volume RAR5 packages:** Parses manifest v2 from the tail of the EXE (without running the EXE or scripts), verifies MD5 & CRC, and publishes to the chosen folder.
- **0.1.3 — Password-protected archives:** Supports manual password entry (kept in memory only and passed to local 7-Zip / InnoExtract / unarc subprocesses; never written to preferences or logs).
- **0.1.1 — RAR5 & multi-part `.exe` + `.bin` handling:** Fixes false symlink blocking on empty link fields in RAR5 listings; reads multi-part `part0.exe` + `part1.bin` / `part2.bin` packages in place without renaming.

### Usage on Android

1. **Install APK** from [Releases](../../releases) and grant **All Files Access** (`MANAGE_EXTERNAL_STORAGE`) as needed so native engines can read adjacent multi-volume files and write to shared game folders. No Root, network, or Accessibility permissions required. Notification permission is optional for background progress.
2. **Select an archive or installer** from trusted sources:
   - For multi-volume ZIP / 7z / RAR, select the **first volume** and keep all volumes with their original filenames in the same directory.
   - For standard Inno Setup / GOG installers, select the `.exe` and keep accompanying `.bin` files alongside it.
   - Standalone FreeArc data archives are extracted per volume.
3. **Choose output folder** (defaults to `Internal Storage/PCGames/<package-name>`). Existing names get a numeric suffix automatically; source archives are preserved. High-speed mode uses up to 6 threads for 7-Zip (use Balanced if the device runs warm).
4. **Start extraction.** Additional packages can be queued sequentially. Do not force-stop the app during an active job. Interrupted `未完成-` folders are kept by default so you can resume (for supported formats).
5. **Import into your container:** Open **Recent Tasks** to copy the output path and inspect up to 10 candidate `.exe` launchers, then point GameHub / DroidDeck to the actual game executable inside the extracted folder (keep the full directory intact).

### Scope & Limitations

- Verified on the build host using the Java controller and ARM64 native binaries against ZIP, 5-volume 7z, Inno Setup 5.6.1 sample, 7-Zip SFX EXE, Chinese paths, name collision handling, path traversal & symlink rejection, missing volumes, encrypted 7z/ZIP, and plain PE rejection. Android UI permission flows, notifications, background keep-alive, large real-world games, and container import were not tested on-device.
- 7-Zip supports attempting RAR, ISO/UDF, CAB, NSIS, etc. (MSI, disk images, and nested archives are extracted as raw files only). InnoExtract 1.9 supports a subset of Inno Setup versions. FreeArc support is experimental (built-in algorithms only). Archives using SREP, LOLZ, XTool, DRM, or custom install scripts should be installed inside the target Windows container instead.
- Path and free-space checks are **not** a security sandbox—only extract files from trusted sources. Do not modify source archives or output folders while a job is running.

### Build from Source

- **Requirements:** Linux, Python 3.9+, JDK 17 or 21, Android SDK `platforms;android-34` and `build-tools;34.0.0` (no Gradle or network download needed). Set `JAVA_HOME` and `ANDROID_HOME` (defaults: `/opt/jdk`, `/opt/android-sdk`). On ARM hosts, ensure `aapt2` and `zipalign` are runnable in `PATH`.
- **Build:** Run `python3 build.py`. Outputs the signed APK and local signing material into `../pcbox-build` (outside the repo). Keep your private keystore safe—APKs signed with a different key cannot upgrade-install over previous builds.
- Prebuilt ARM64 native libraries live in `lib/arm64-v8a` and can be replaced before building.

### License & Attribution

- App layer: **GPL-3.0** (see [LICENSE](LICENSE)). Native components retain their original licenses (see `assets/licenses/`).
- InnoExtract, `unarc`, and related native dependencies/build references originate from [BFE](https://github.com/The412Banner/BFE/tree/b1187d7ce7aee62419b621b3ef2370dd5a3a0b0d) (none of BFE's file manager, server, Root, or cloud features are included).
- `7zz` is from Termux `7zip 26.06 aarch64` (original `.deb` SHA-256: `9410005c7d7b626061ed4c1668f7e5b27c7a7b510d2dcd44bb41bf1e6ad5d021`).
- `vendor/` contains upstream reference source tarballs and BFE build materials; the repository contains no signing keys or user files.

---

## 中文

### PC 解包大师（PC-Unpack for Android）0.1.8

0.1.8：界面更新。主操作固定在底部，按钮文字随状态切换（选择安装包、开始解包、添加下一个包、加入队列）；按钮增加按压涟漪反馈；速度模式去掉线程数字并补充读屏描述；最近任务默认显示最近 3 条，可展开全部；已选包后顶部按钮变为“更换文件”。

0.1.7：普通未加密的 7-Zip / RAR / ZIP 增加“继续上次解压”。重新选择同一首卷/原包后，若输出目录里存在对应的“未完成-”目录，可选择逐个校验旧文件 CRC：完整且匹配的文件直接复用，缺失或损坏的文件才重新解压；不会把截断文件当成完整文件。请先退出旧目录中运行的游戏。半截文件不能逐块拼接；加密包续解未实测，Inno、FreeArc、XDGAME 暂不支持续解。

0.1.7：解包失败后，读取来源目录里的小型 MD5 校验清单（例如“点我校验文件完整性.bat”、.md5、.sfv），核对相关分卷/原包，并在“最近任务”的错误信息中显示需要重新下载的文件名（例如 TFBK.part06.rar）。没有可用清单或清单未覆盖对应文件时，仍只能依据解压错误提示。来源文件只读，不修改原包。

0.1.6：增加 XDGAME 多卷 RAR5 绿色包。同名 part00.exe、part01.bin 到末卷放在一起，任选一项即可。按清单检查缺卷和大小，写入前先只读校验全部分卷 MD5，失败时一次列出所有散列不符的分卷。通过后才在私有缓存中建立工作副本，同时再次核对 MD5；只在副本上处理 RAR5 卷尾标记后的零填充。安装期间须有全部数据卷总大小、解压大小、文件系统开销与 384 MiB 余量的可用空间。清单从 EXE 尾部 64 MiB 范围内流式读取，最多 40 万文件、999 卷。预览不保留文件索引。安装完成不代表能在兼容层运行。

0.1.5：支持 XDGAME 绿色安装（清单版本 2，单卷 RAR5，ArchiveRoot 为空）。同名 EXE 与 BIN 同目录，任选一个后点击“直接安装”。仅解析安装清单，不执行安装脚本、外链或 EXE。清单限定在 EXE 尾部 32 MiB 内、最大 4 MiB。先在应用私有缓存创建一份 BIN 大小的临时归档，同时核对原始 MD5，接着检查路径、解压并验证 CRC，对照清单核对文件数、相对路径和大小。成功后按 DirectoryName 发布到所选目录，优先显示清单指定的主程序。MD5 用于核对数据，不证明来源可信。失败或取消时删除临时归档，解压到一半的游戏文件按原规则保留。应用被强行终止时，下次启动任务会清理私有临时归档。

0.1.3：加密安装包支持手动输入密码。在“加密安装包？手动输入密码”里预填，或解包时被要求输入。密码只在内存中传给本地 7-Zip / InnoExtract / unarc 子进程，不写入偏好设置、记录或日志；解包结束后随任务释放。密码错误会重新提示，任务保留在“最近任务”里可重试，不丢队列。实测加密 7z（含加密包头）和加密 ZIP 的无密码、错密码、正确密码、同任务重试四种情况。

0.1.1：修复 7-Zip 在 RAR5 清单所有条目中输出空链接字段时的误拦截；保留真实链接拦截。对同名 part0.exe + part1.bin、part2.bin 等包装，校验 RAR 签名后从第一份 BIN 读取，原地联读，无须改名。只需选一个入口。实测三卷 RAR5 清单，不代表已经验证所有文件或启动。

独立中文版 Android ARM64 解包工具。面向 Android 11+，使用共享内部存储。它把安装包里的程序文件写到可见目录，不需要安装 BFE、Termux、DSH 或 Wine，不执行用户选择的 PC 程序。不是盖世游戏、DroidDeck 或 BFE 官方发行版。

### 手机上使用

1. 手动安装 APK。阅读说明后按需开启本应用的「所有文件访问权限」，用于原生引擎按路径读取相邻分卷、写共享游戏目录。权限范围大，用完可以撤回。无需 Root、联网或无障碍服务。通知授权可选，供查看后台进度。
2. 从「浏览手机文件」选择可信的压缩包或安装器。ZIP、7z、RAR 分卷选首卷，所有卷保持原名放同一目录。标准 Inno Setup/GOG 一般点 EXE，旁边的 BIN 不要移动。独立 FreeArc 数据包按单卷试提取，不会把多个数据包合并到同一目录。
3. 默认输出到内部存储下的 PCGames / 包名。点位置可改为已有文件夹。重名自动追加编号，原包保留。可先试高速（7-Zip 线程上限 6），设备较热试均衡。只有支持并行的解码器才有加速；界面根据引擎百分比估算平均速度、剩余时间，没有百分比就只显示时间和可用信息。
4. 点击「开始解包」。可继续选择包加入串行队列；“完成当前后暂停”不冻结当前任务。队列不跨进程恢复；不要在任务运行时强行停止应用。已处理的最近 20 项仅在本机保存。中断后的“未完成-”目录默认保留，可重新选择同一原包后点「继续上次解压」校验并补齐；隐藏 .pcbox-*.partial 目录需要确认后自己清理。未完成目录不能当作完整游戏。
5. 「最近任务」可复制目录、查看最多 10 个候选启动 EXE。到盖世游戏或 DroidDeck 的本地添加入口手动选实际游戏 EXE（可能在 app 或 Binaries/Win64）。不要只移动 EXE，要保留整个目录。程序不模拟注册表、运行库、安装脚本或验证游戏是否可运行。

### 范围与限制

- 在构建机运行实际 Java 控制器及 ARM64 原生引擎，验证 ZIP、五卷 7z、Inno Setup 5.6.1 示例及 7-Zip 自解压 EXE。验证中文路径、同名保护、取消前检查、路径越界、符号链接、缺卷、密码包、普通 PE 拒绝。没有在安装后的 Android UI 内验证权限流程、通知、后台保活、实际大型游戏速度或两款容器导入。
- 7-Zip 可尝试 RAR、ISO/UDF、CAB、NSIS 等；MSI、磁盘镜像和嵌套压缩包仅作文件提取，不保证形成可运行目录。InnoExtract 1.9 仅支持部分版本。FreeArc 为实验性支持，只尝试内置算法和能够完整读取清单的数据卷。实测过 XDGAME 单卷 RAR5 绿色安装，未实测 ISO、FreeArc 游戏。已实现普通未加密 7-Zip/RAR/ZIP 的“校验后续解”（复用 CRC 通过的旧文件，重解缺失/损坏文件；不支持逐块续写半截文件；加密包续解未实测，Inno、FreeArc、XDGAME 暂不支持续解），未实测大型真实游戏的续解。分卷重下提示依赖来源目录中的 MD5 校验清单，未覆盖所有来源；自动合并多个独立安装器或模拟 Windows 安装仍未实现。含 SREP、LOLZ、XTool 等特殊算法、DRM 或特殊安装脚本时可改在目标容器内安装。
- 目录检查与剩余空间检查不是沙箱，也不保证抵御恶意归档。只处理可靠来源文件。空间估算按可读取的清单进行；Inno 大小有舍入，解包中仍可能需要额外空间。不要在解包期间改动源包、分卷或工作目录。

### 从源码构建

Linux，Python 3.9+、JDK 17 或 21、Android SDK platform 34 和 build-tools 34.0.0。设置 JAVA_HOME、ANDROID_HOME；默认 /opt/jdk 和 /opt/android-sdk。ARM 主机还需要 PATH 内可运行的 aapt2、zipalign。运行 `python3 build.py`；会在项目外的 pcbox-build 生成 APK 以及私有签名材料。请保护私钥，勿公开。自行生成的不同签名不能覆盖安装旧签名的版本。无需 Gradle 下载依赖。原生库来自 lib/arm64-v8a；可在编译前替换并重新签名。tests 里的普通 Java 测试仅在可以运行 Android bionic ARM64 可执行文件的平台使用，Windows 测试样本未随包分发。Smoke 参数依次为原生库绝对目录、临时目录和可选的正常样本；Negative 后接应被拒绝的异常样本。

### 许可与来源

应用层为 GPL-3.0，原生组件各保留原许可，见 LICENSE 及 assets/licenses。BFE 仓库 https://github.com/The412Banner/BFE/tree/b1187d7ce7aee62419b621b3ef2370dd5a3a0b0d 提供了 InnoExtract、unarc 和对应依赖及说明；未打包 BFE 的其他文件管理、服务器、Root 或云功能。7zz 使用 Termux 7zip 26.06 aarch64，原 deb SHA-256 `9410005c7d7b626061ed4c1668f7e5b27c7a7b510d2dcd44bb41bf1e6ad5d021`。vendor 里是主要上游参考源码压缩包与 BFE 构建材料，并非声称由这些源码逐字节复现供应商预编译文件。完整应用构建直接使用已附带的原生库。未包含任何签名私钥或用户文件。
