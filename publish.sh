#!/usr/bin/env bash
# nagisafetch 发布脚本
#
# 用法：
#   ./publish.sh check     # 只检查：版本号、测试、工作区、tag 是否已存在
#   ./publish.sh tag       # 打 annotated tag，同时推到 GitHub 和 CNB
#   ./publish.sh release   # 在 GitHub 建 release（tag 要先推上去）
#
# 版本号从 nagisafetch 里的 __version__ 读，不在这里写死。
# 远程名默认 origin = GitHub、cnb = CNB，可用环境变量覆盖。
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
GH_REMOTE="${GH_REMOTE:-origin}"
CNB_REMOTE="${CNB_REMOTE:-cnb}"

# The packaged module owns the version; pyproject.toml reads the same attribute.
VER="$(sed -n 's/^__version__[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$DIR/nagisafetch_pkg/__init__.py" | head -1)"
TAG="v$VER"

fail() { echo "错误: $*" >&2; exit 1; }

[ -n "$VER" ] || fail "读不到 __version__，检查 nagisafetch 第一屏"

# Only the CLI tree decides whether a release can go out. Android work lives on
# its own branches and must never block a PyPI tag.
CLI_PATHS=("nagisafetch" "nagisafetch_pkg" "tests" "examples" "pyproject.toml" "README.md" "LICENSE" "NOTICE")

cli_dirty() {
    git -C "$DIR" status --porcelain -- "${CLI_PATHS[@]}" 2>/dev/null
}

check() {
    echo "==> 版本 $VER（tag $TAG）"

    echo "==> CLI 工作区"
    dirty="$(cli_dirty)"
    [ -z "$dirty" ] || fail "CLI 有未提交的改动，先提交再发版:\n$dirty"
    echo "    干净（其余目录的改动不影响 CLI 发版）"

    echo "==> 分支"
    BRANCH="$(git -C "$DIR" rev-parse --abbrev-ref HEAD)"
    [ "$BRANCH" = "master" ] || echo "    注意: 当前在 $BRANCH，不是 master"

    echo "==> 测试"
    (cd "$DIR" && python3 -m unittest discover -s tests 2>&1 | tail -3)

    echo "==> tag 是否已存在"
    if git -C "$DIR" rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
        fail "本地已有 $TAG，先删除或换个版本号"
    fi
    echo "    本地无 $TAG"
}

tag() {
    check
    echo "==> 创建 annotated tag"
    git -C "$DIR" tag -a "$TAG" -m "$TAG"

    echo "==> 推送到 $GH_REMOTE 和 $CNB_REMOTE"
    git -C "$DIR" push "$GH_REMOTE" "$TAG"
    git -C "$DIR" push "$CNB_REMOTE" "$TAG"

    echo "==> 校验两边指向同一个 tag 对象"
    GH_SHA="$(git -C "$DIR" ls-remote "$GH_REMOTE" "refs/tags/$TAG" | awk '{print $1}')"
    CNB_SHA="$(git -C "$DIR" ls-remote "$CNB_REMOTE" "refs/tags/$TAG" | awk '{print $1}')"
    echo "    GitHub: $GH_SHA"
    echo "    CNB   : $CNB_SHA"
    [ "$GH_SHA" = "$CNB_SHA" ] || fail "两边 tag 不一致"
    echo "==> 完成。下一步: ./publish.sh release"
}

release() {
    command -v gh >/dev/null || fail "缺 gh CLI"
    gh auth status >/dev/null 2>&1 || fail "gh 没登录，先 gh auth login"

    if gh release view "$TAG" >/dev/null 2>&1; then
        echo "==> $TAG 的 release 已存在，跳过"
        return
    fi

    echo "==> 创建 GitHub release"
    gh release create "$TAG" --title "$TAG" --generate-notes
}

case "${1:-}" in
    check)   check ;;
    tag)     tag ;;
    release) release ;;
    *) echo "用法: $0 {check|tag|release}"; exit 1 ;;
esac
