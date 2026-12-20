# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

原生 Android（Java + 手写 LinearLayout，无 Gradle / 无 Material 依赖），`build.py` 直接调用 aapt2 / javac / d8 / apksigner。

## Users

需要在 Android 手机上把 PC 游戏压缩包 / 安装器解包出来、再导入 Winlator 类容器（盖世游戏、DroidDeck）的玩家。使用场景通常在手机上、单手操作、等待时间较长，对“解包到哪了、能不能继续”最敏感。

## Product Purpose

离线解包 PC 游戏安装包与压缩包到可见共享目录，供容器导入。不运行用户选择的 EXE、不联网、不需要 Root。

## Positioning

在手机上直接解包并落到盖世游戏 / DroidDeck 能读到的目录，且对多卷、加密、XDGAME 绿色包、中断续解都做了处理；这是普通文件管理器做不到的。

## Operating Context

- 用户从下载目录选中安装包或首卷，默认输出到内部存储 / PCGames。
- 解包过程可能很长，应用在后台跑前台服务，用户会切走再回来。
- 解包完成后去“最近任务”复制目录或候选 EXE，再到容器里手动选游戏主程序。

## Capabilities and Constraints

- 支持 7-Zip / RAR / ZIP / Inno Setup / FreeArc / XDGAME 单卷与多卷。
- 中断续解：未完成目录逐个校验 CRC 后复用。
- 密码只在内存中保存，不写入磁盘与日志。
- 约束：不引入 Gradle、Material 依赖或联网能力；保持 `build.py` 构建链。
- 术语固定：「开始解包」「继续上次解压」「最近任务」「候选 EXE」。

## Brand Commitments

- 名称：PC 解包大师（PC-Unpack for Android）。
- 主色青绿 `#006957`，深墨 `#132d35`，薄荷 `#80f5c5`，浅底 `#f2f5f8`。

## Evidence on Hand

- 界面代码：`src/cn/pcbox/unpack/Main.java`（全部 UI 在代码里构建）。
- 主题：`res/values/styles.xml`；图标：`res/drawable/box.xml`。
- 产品说明：`README.md`。

## Product Principles

- 任务优先：任何时刻主操作（选包 / 开始）一眼可见、拇指可达。
- 状态诚实：进度、速度、剩余时间只显示真实可得的信息。
- 克制：单页完成，不引入多余层级和装饰。

## Accessibility & Inclusion

- 触摸目标不小于 48dp。
- 系统返回键可用；不依赖颜色单独表达状态。
