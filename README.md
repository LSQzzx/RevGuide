<h1 align="center">RevGuide</h1>

<p align="center"><strong>在原生 Ghidra 里跟随 AI 分析，从报告中的结论回到代码现场。</strong></p>

<p align="center">
  <a href="https://github.com/LSQzzx/RevGuide/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/LSQzzx/RevGuide?label=Release&amp;color=2463eb"></a>
  <a href="https://github.com/LSQzzx/RevGuide/actions/workflows/release.yml"><img alt="macOS Release" src="https://github.com/LSQzzx/RevGuide/actions/workflows/release.yml/badge.svg?event=push"></a>
  <img alt="macOS Apple Silicon" src="https://img.shields.io/badge/macOS-Apple%20Silicon-24292f?logo=apple">
  <a href="https://github.com/NationalSecurityAgency/ghidra/releases/tag/Ghidra_12.1.2_build"><img alt="Ghidra 12.1.2" src="https://img.shields.io/badge/Ghidra-12.1.2-b42318"></a>
  <a href="LICENSE"><img alt="License Apache 2.0" src="https://img.shields.io/badge/License-Apache%202.0-16865d"></a>
</p>

<p align="center">
  <a href="https://github.com/LSQzzx/RevGuide/releases/latest"><strong>下载 macOS 版</strong></a> ·
  <a href="#quick-start">Quick Start</a> ·
  <a href="#注意点引导">注意点引导</a> ·
  <a href="#跨视图对照">自动双栏</a> ·
  <a href="#从一步追问到完整报告">截图导览</a> ·
  <a href="docs/USER_GUIDE.md">使用指南</a> ·
  <a href="docs/DEVELOPMENT.md">开发与发布</a> ·
  <a href="docs/CHANGELOG.md">更新记录</a>
</p>

RevGuide 是面向 Apple Silicon Mac 的静态逆向分析工作台。你可以让 AI 带着问题阅读程序，也可以随时暂停，在内嵌的 Ghidra CodeBrowser 中接手操作。**点击讲解里的彩色词语，就能定位到支持这句话的代码或数据。**

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/WorkspaceDark.png">
  <img src="docs/screenshots/Workspace.png" alt="第 3 步的三个注意点，虚线从 AI 讲解分别指向 Ghidra 中的四字节常量、return -1 和 return 0">
</picture>

## 注意点引导

为什么同一个函数有时返回 `-1`，有时返回 `0`？上图是[教学样本](fixtures/demo.c)的第 3 步。沿着右侧讲解中的三条虚线，逐一核对 `inspect_header` 的判断条件和返回值。

| 讲解中的注意点 | Ghidra 中的证据 | 含义 |
| --- | --- | --- |
| `DEMO` | `0x4f4d4544` | 按小端序读取，文件头的前四个字节应为 `44 45 4D 4F` |
| 标记不匹配 | `return -1` | 第一项检查失败，函数立即返回 |
| 版本或标志不符合要求 | `return 0` | 标记正确，但版本号不等于 1，或 `flags` 的最低位为 0 |

在应用中，悬停可以突出对应连线。目标在屏幕外时，箭头指向视图边缘，点击彩色词语即可定位。带 ↗ 的步骤链接会打开当时的分析现场。

## 跨视图对照

打开「跟随」和「自动双栏」后，如果证据分布在不同视图，RevGuide 会并排显示优先级最高的两个。下图左栏是反编译器，右栏是字符串表。两边高亮的常量和字符串都对应 `DEMO`。

![自动双栏将伪代码与 Defined Strings 并排显示，右侧悬停预览第三个注意点对应的汇编指令](docs/screenshots/TwoViews.png)

想看第三个注意点？悬停在「对应指令」上先读预览，点击后[右栏切换到 Listing，左栏保留伪代码](docs/screenshots/Listing.png)。如果所有注意点都在同一视图里，工作区会沿用原来的布局。

## Quick Start

### 1. 安装

在 [GitHub Releases](https://github.com/LSQzzx/RevGuide/releases/latest) 下载匹配的 `RevGuide-<版本>-arm64.dmg` 和 `.dmg.sha256`，在下载目录运行下面的命令校验文件。将版本号替换为实际下载的版本。

```sh
shasum -a 256 -c RevGuide-1.7.1-arm64.dmg.sha256
```

确认输出为 `OK` 后，打开 DMG，把 **RevGuide** 拖入「应用程序」。安装包内置 Java 21 和 Ghidra 12.1.2，采用本地临时签名，尚未经过 Apple 公证。模型服务需单独配置。

### 2. 打开第一个样本

选择「新建分析」，拖入有权分析的文件，按 ⌘Enter 导入。支持 ARM64 Mach-O、ARM64 ELF、Android ARM64 SO 和 x86-64 PE。导入、手动浏览与历史回放均可离线使用。

如果已安装 Xcode Command Line Tools，可以用仓库中的[教学样本](fixtures/demo.c)体验截图里的流程。在仓库根目录运行以下命令，然后导入生成的 `demo`。

```sh
clang -O1 fixtures/demo.c -o demo
```

### 3. 连接模型，核对第一条结论

在「设置 → 模型服务」填写 Base URL、模型 ID 和服务所需的 API Key。选择支持 **Chat Completions 和工具调用** 的 OpenAI 兼容服务。测试连接并保存后，在右侧输入一个目标。

> 从 main 开始，找到文件头校验逻辑。哪四个字节决定了输入能否通过第一项检查？请指出对应的代码和失败时的返回值。

AI 没有固定分析步数上限。你可以暂停、单步执行或切换到自由浏览。找到文件头检查后，试着点击讲解里的彩色词语定位代码，再用「旁路提问」追问常量 `0x4f4d4544` 与 `DEMO` 的关系。不同模型给出的步骤和注意点可能不同。

> [!IMPORTANT]
> 启用 AI 后，相关代码片段、样本信息和分析记录会发送给所选模型服务，可能产生费用。密钥保存在 macOS 钥匙串。AI 可以修改当前分支中的名称、注释和类型，重要项目建议先建分支。请只分析已获授权的样本。

## 从一步追问到完整报告

### 步骤讲解与旁路提问

时间轴可以按步回放，也可以在「实时」与「历史」之间切换。下图左侧是第 3 步的讲解，右侧是点击「就这一步提问」后的回答。旁路问答单独保存在这一步，不会改变主分析进度，也不会写进报告。

<table>
  <tr><th width="50%">步骤讲解</th><th width="50%">旁路提问</th></tr>
  <tr>
    <td valign="top" align="center"><img width="320" src="docs/screenshots/Walkthrough.png" alt="步骤讲解中的彩色注意点、历史步骤链接和工具详情"></td>
    <td valign="top" align="center"><img width="320" src="docs/screenshots/SideQuestion.png" alt="针对第 3 步单独追问小端字节序，将常量还原成 DEMO"></td>
  </tr>
</table>

### 分析图谱与报告

下图中，第 3 步的比较语句和第 4 步的标注共同支持「文件格式检查」这个判断。在图谱中选择节点，可以查看依据或跳回对应步骤。历史回放从本地快照还原 Ghidra 数据库。想尝试另一套命名或结构体定义，可以从该步骤新建独立分支。

![教学样本的分析图谱，展示文件头检查的证据和假设](docs/screenshots/EvidenceMap.png)

分析进行中，报告只展示截至当前步骤的内容。会话完成后，即使回放到第 3 步，也能看到全部 5 步的报告。点击引用编号可以回到证据所在的步骤，右上角支持复制和导出 Markdown。

![已完成会话的完整分析报告，时间轴停在历史第 3 步，报告引用链接指向第 4 步](docs/screenshots/Report.png)

<sub>截图来自 RevGuide v1.7.1 和自编译的 demo。讲解与旁路问答使用可重复的测试响应，代码、指令和字符串来自原生 Ghidra 视图。</sub>

## 从源码运行

需要 Apple Silicon Mac、Xcode Command Line Tools 和 JDK 21。

```sh
git clone https://github.com/LSQzzx/RevGuide.git
cd RevGuide
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
scripts/prepare
scripts/run
```

`scripts/prepare` 下载并校验固定版本的 Ghidra，在仓库的 `.deps/` 下准备原生组件。构建与启动不会修改系统中已有的 Ghidra 安装。

- [使用指南](docs/USER_GUIDE.md) · 模型设置、快捷键、历史回放与数据目录
- [架构说明](docs/ARCHITECTURE.md) · 桌面界面、分析引擎与会话存储
- [开发与发布](docs/DEVELOPMENT.md) · 测试、DMG 打包和 GitHub Actions 正式版本标签
- [验证记录](docs/VALIDATION.md) · 已验证的功能和已知限制

## License

RevGuide 采用与 [Ghidra](https://github.com/NationalSecurityAgency/ghidra) 相同的 [Apache License 2.0](LICENSE)。内置的 Ghidra、Java 运行时和其他第三方组件保留各自的许可条款，详见[第三方声明](docs/THIRD_PARTY.md)。
