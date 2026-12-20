---
name: PC 解包大师
description: 离线 PC 游戏安装包解包工具（Android 原生）
colors:
  ink: "#132d35"
  teal: "#006957"
  mint: "#80f5c5"
  soft: "#e1f5ed"
  sub: "#516971"
  paper: "#ffffff"
  bg: "#f2f5f8"
  danger: "#a2322c"
  danger-soft: "#ffeeeb"
rounded:
  card: "20px"
  control: "14px"
  chip: "10px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "13px"
  lg: "18px"
  xl: "24px"
components:
  card:
    backgroundColor: "{colors.paper}"
    rounded: "{rounded.card}"
    padding: "17px 16px"
  button-primary:
    backgroundColor: "{colors.teal}"
    textColor: "{colors.paper}"
    rounded: "{rounded.control}"
    padding: "12px"
  button-tonal:
    backgroundColor: "{colors.soft}"
    textColor: "{colors.teal}"
    rounded: "{rounded.control}"
    padding: "12px"
  button-danger:
    backgroundColor: "{colors.danger-soft}"
    textColor: "{colors.danger}"
    rounded: "{rounded.control}"
    padding: "12px"
---

## Overview

单页纵向滚动的解包工作台。页面结构为：品牌行 → 存储与权限 → 源文件卡（深色 hero）→ 位置与线程卡 → 任务进度卡 → 最近任务。模式为 Operate，界面必须让任务流程一眼可读。

## Colors

- 主色青绿 `#006957` 用于主按钮、进度条、激活态。
- 墨色 `#132d35` 用于标题；次级文字 `#516971`。
- 薄荷 `#80f5c5` 用于深色 hero 上的高亮文字与浏览按钮。
- 浅底 `#f2f5f8`，卡片白 `#ffffff`，柔和底 `#e1f5ed`。
- 危险色 `#a2322c` 配浅红底 `#ffeeeb`。

## Typography

- 系统无衬线；标题 18–22sp 粗体，正文 13–15sp，说明 11–12sp。
- 行距 1.12；不使用自定义字体。

## Layout

- 页面左右留白 18dp，顶部 20dp。
- 卡片纵向间距 13dp；卡内元素间距 6–19dp。
- 触摸目标最小高度 46–54dp。

## Elevation & Depth

- 扁平，无阴影；靠卡片圆角与底色分层。

## Shapes

- 卡片圆角 20dp，按钮与输入 14dp，小标签 10dp。
- 图标与 logo 为 43dp 圆角方形。

## Components

- **按钮**：`TextView` 充当，居中、粗体、最小高度 46dp；主按钮实心青绿，次级为柔和底。
- **卡片**：白底圆角容器，内边距 17×16dp。
- **线程分段**：三段并排，激活项青绿底白字，未激活浅灰底。
- **进度**：水平 ProgressBar + 右侧百分比。
- **历史卡**：状态行 + 文件名 + 摘要 + 路径 + 操作按钮。

## Do's and Don'ts

- 保持单页与青绿主色；不要引入 Material 组件库或 Gradle。
- 不要把主操作埋到需要滚动才能看到的位置（待优化）。
- 不要用颜色单独表达状态，状态需配文字。
