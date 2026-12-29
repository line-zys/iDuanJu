# i短剧 · Android 版（个人维护 Fork）

> 本仓库 Fork 自 [my-name-is-alan/iDuanJu](https://github.com/my-name-is-alan/iDuanJu)，**只保留并发布 Android 版本**（手机 / 平板 / TV 通用）。
> iOS / iPadOS 与 PC 桌面端（macOS / Windows）代码已在本 Fork 中移除；如需其他平台请前往上游仓库。
> 本项目完全免费、开源，遵循 **GPL-3.0** 协议，禁止任何形式的付费分发或售卖。

## 本 Fork 特性

- 基于上游 Android 版（含插件、漫画、小说、音乐、Telegram 频道等模块化能力）
- **Android 离线下载**（本地下载管理、离线模式开关）
- **短剧之家风格定制 UI** 与 Liquid Glass 主题面板
- **Liquid Glass 材质升级（P0）**：新增 iOS 26 / iOS 27 / iOS 27 清透预设，饱和度、边缘描边、边缘高光、暗边吸收、磨砂云雾、近轴透镜、色调曲线、倒角厚度、光照角度、环境光、菲涅尔增益实时可调；新增滚动边缘渐进模糊（ProgressiveBlur）与选中透镜内容折射（LensContentWarp）
- **Liquid Glass 组件补齐（P1）**：可收起/可拖拽/带底部配件与尾部按钮的 `GlassTabBar`、水滴变形 `GlassMorphSheet`、箭头 `GlassPopover`、非阻塞 `GlassTip`、分组列表 `GlassGroupedSection`/`GlassListTile`/`GlassDisclosureGroup`、`GlassStepper`、`GlassPalettePicker`、`GlassSwipeActions`、`GlassDatePicker`（紧凑/图形/滚轮）、`GlassTextMagnifier`、子菜单 `GlassSubMenuItem` 与 `GlassSegmentedControl`
- 每天自动同步上游 `main`（自动剥除非 Android 代码，冲突时自动提 Issue 提醒），同步成功自动发布 Android APK
- 固定签名指纹，支持直接覆盖安装与 App 内检查更新

## 下载与安装

前往**本仓库**的 [Releases](https://github.com/line-zys/iDuanJu/releases) 页面，下载名称以 **（Android）** 结尾的最新版本中的 `.apk` 文件（不要下载 Source code）。

安装后请在「我的 → 插件 / 小说 / Telegram 频道」等处导入你自己的插件或配置。**本仓库与 Releases 不提供任何内置片源、插件或书源。**

## 出包方式

- **自动**：每天北京时间 11:17（UTC 03:17）由 `每日同步上游并出 Android 包` 工作流检查上游；有上游更新且无冲突时自动合并并触发 Android 出包。
- **手动**：GitHub `Actions` → `Android 出包` → `Run workflow`（分支选 `main`）。手动运行 `每日同步上游并出 Android 包` 时也可勾选 `force_build` 强制出一次包。

每次构建会发布 `v<版本>.<构建号>-android` 标签的 Release，仅包含 Android `.apk`，并经过签名 SHA-256 指纹校验。

## 仓库目录结构（纯 Android）

- `android/`：Android 应用与核心模块源码
- `STVTests/Fixtures/`、`STV/Resources/Licenses/`：Android 构建和测试沿用的夹具与许可证文本
- `shared/`、`examples/plugins/`、`configs/`：Android 单元测试与插件规范相关资源
- `scripts/strip-non-android.sh`：上游同步后自动剥离 iOS / 桌面端代码的幂等脚本

## 许可证与免责声明

[GPL-3.0](LICENSE)。第三方组件及其许可见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。

本 App 是通用播放与阅读框架，不内置、不提供、不存储、不分发任何受版权保护的内容；通过插件或配置导入的内容由使用者自行负责。
