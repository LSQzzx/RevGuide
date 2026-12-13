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
  <a href="docs/USER_GUIDE.md">使用指南</a> ·
  <a href="docs/DEVELOPMENT.md">开发与发布</a> ·
  <a href="docs/CHANGELOG.md">更新记录</a>
</p>

RevGuide 是面向 Apple Silicon Mac 的静态逆向分析工作台。你可以在内嵌的 Ghidra CodeBrowser 中操作反编译器、汇编列表和符号树，同时查看 AI 这一步要验证什么、调用了哪个工具，以及哪些代码支持它的判断。

![RevGuide 主窗口，原生 Ghidra、右侧步骤讲解和底部时间轴](docs/screenshots/Workspace.png)

## 可以做什么

- **跟随分析** · 从某个函数出发，跟随高亮地址核对证据。可随时暂停、单步执行或切换到自由浏览。没有固定分析步数上限。
- **就地提问** · 在时间轴选中一步，单独追问这段代码的含义。问答保留在该步，不进入主分析上下文和报告。
- **回到历史现场** · 从本地快照还原当时的 Ghidra 数据库。从某一步创建独立分支，尝试另一套命名或结构体定义。
- **审阅和导出** · 在图谱中查看函数、假设和证据之间的关系。报告支持按步骤查看、跳回代码和导出 Markdown。

## Quick Start

### 1. 安装

在 [GitHub Releases](https://github.com/LSQzzx/RevGuide/releases/latest) 下载匹配的 `RevGuide-<版本>-arm64.dmg` 和 `.dmg.sha256`，在下载目录运行下面的命令校验文件。将版本号替换为实际下载的版本。

```sh
shasum -a 256 -c RevGuide-1.4.4-arm64.dmg.sha256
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

在右侧查看判断依据，点证据编号回到对应步骤。试着通过「旁路提问」追问为什么常量 `0x4f4d4544` 对应 `DEMO`，再用[样本源码](fixtures/demo.c)核对答案。

> [!IMPORTANT]
> 启用 AI 后，相关代码片段、样本信息和分析记录会发送给所选模型服务，可能产生费用。密钥保存在 macOS 钥匙串。AI 可以修改当前分支中的名称、注释和类型，重要项目建议先建分支。请只分析已获授权的样本。

## 界面截图

以下界面来自自编译的 `demo`。截图中的讲解和问答使用可重复的测试响应，便于与源码对照。

<table>
  <tr><th width="50%">步骤讲解</th><th width="50%">旁路提问</th></tr>
  <tr>
    <td valign="top" align="center"><img width="320" src="docs/screenshots/Walkthrough.png" alt="讲解校验条件和反编译结果"></td>
    <td valign="top" align="center"><img width="320" src="docs/screenshots/SideQuestion.png" alt="针对当前步骤追问小端字节序"></td>
  </tr>
</table>

### 分析图谱

选择节点可以查看依据或打开对应的历史步骤。下图展示文件头校验的证据如何关联到分析假设和最终报告。

![示例的证据、假设、标注和报告](docs/screenshots/EvidenceMap.png)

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
