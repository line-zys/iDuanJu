#!/usr/bin/env bash
# 把本仓库裁剪为「纯 Android」目录结构。
# 首次精简和每次合并上游后都会执行，必须保持幂等（文件不存在时不报错）。
# 注意：STVTests/Fixtures、STV/Resources/Licenses、examples/plugins、shared/、configs/
# 是 Android 的 Gradle 构建或单元测试直接引用的资源，不能删除。
set -euo pipefail
cd "$(dirname "$0")/.."

# 1. 非 Android 工程目录与配置
rm -rf \
  desktop \
  Packages \
  STVUITests \
  prototypes \
  .github/ISSUE_TEMPLATE \
  .github/scripts \
  scripts/novel-validation
rm -f \
  project.yml \
  .swift-format \
  .swiftlint.yml \
  scripts/package.sh \
  scripts/check-hg-current.swift

# 2. STV 只保留打包进 APK 的开源许可目录（所有 .swift / 资源 / iOS 配置删除）
if [ -d STV ]; then
  find STV -type f ! -path 'STV/Resources/Licenses/*' -delete
  find STV -depth -type d -empty -delete
fi

# 3. STVTests 只保留 Android 测试引用的 Fixtures
if [ -d STVTests ]; then
  find STVTests -type f ! -path 'STVTests/Fixtures/*' -delete
  find STVTests -depth -type d -empty -delete
fi

# 4. 清理体积大的 iOS/iPad 设计稿和截图（保留插件规范等 Markdown 文档）
rm -rf docs/design docs/screenshots

# 5. 工作流白名单：只允许 Android 出包与每日上游同步
if [ -d .github/workflows ]; then
  for f in .github/workflows/*.yml .github/workflows/*.yaml; do
    [ -e "$f" ] || continue
    case "$(basename "$f")" in
      android-offline-download.yml|sync-upstream.yml) ;;
      *) rm -f "$f" ;;
    esac
  done
fi

echo "非 Android 代码清理完成。"
