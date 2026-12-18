#!/usr/bin/env bash
set -euo pipefail

# MyHongguo 移动端（iOS / Android）上游（margbug01/MyDouyin）版本对比与红果差异筛选脚本
# 规则：
#   1. 先对比本地 main、上游 upstream/main、最新 Tag 与 mobile/myhongguo 已同步基线；
#   2. 若远端有新提交且未传 --check-only，则仅更新本地 main（绝不切换分支、绝不修改 mobile/myhongguo）；
#   3. 仅筛选与红果短剧（MyHongguo）相关的差异并分类输出，等待确认后再决定是否移植。

REMOTE="upstream"
UPSTREAM_BRANCH="main"
MOBILE_BRANCH="mobile/myhongguo"
CHECK_ONLY=0
SHOW_PATCH=0
CUSTOM_SINCE=""

usage() {
  cat <<'EOF'
用法: mobile/check-upstream.sh [选项]

选项:
  --check-only     仅对比版本与差异，不执行 git fetch / 不更新本地 main
  --since <ref>    指定差异对比起点（默认自动取 git merge-base main mobile/myhongguo）
  --patch          额外输出 internal/hg 与 go.mod 的代码 diff
  -h, --help       显示帮助
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --check-only) CHECK_ONLY=1; shift ;;
    --patch) SHOW_PATCH=1; shift ;;
    --since)
      [[ $# -ge 2 ]] || { echo "错误: --since 需要指定 ref" >&2; exit 2; }
      CUSTOM_SINCE="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "未知参数: $1" >&2; usage >&2; exit 2 ;;
  esac
done

REPO_ROOT="$(git rev-parse --show-toplevel)"
cd "$REPO_ROOT"

CURRENT_BRANCH="$(git symbolic-ref --short HEAD 2>/dev/null || git rev-parse --short HEAD)"
LOCAL_MAIN_SHA="$(git rev-parse --verify "$UPSTREAM_BRANCH" 2>/dev/null || true)"
if [[ -z "$LOCAL_MAIN_SHA" ]]; then
  echo "错误: 本地不存在分支 $UPSTREAM_BRANCH" >&2
  exit 1
fi
LOCAL_MAIN_DESC="$(git describe --tags --always "$UPSTREAM_BRANCH")"

MOBILE_REF="$MOBILE_BRANCH"
if ! git rev-parse --verify "$MOBILE_REF" >/dev/null 2>&1; then
  MOBILE_REF="HEAD"
fi
MOBILE_SHA="$(git rev-parse --short "$MOBILE_REF")"
BASE_BEFORE="$(git merge-base "$UPSTREAM_BRANCH" "$MOBILE_REF")"
BASE_BEFORE_SHORT="$(git rev-parse --short "$BASE_BEFORE")"
BASE_BEFORE_DESC="$(git describe --tags --always "$BASE_BEFORE")"

# 1. 查询远端最新 main 与最新版本号 Tag（不改动本地仓库）
REMOTE_HEAD_LINE="$(git ls-remote "$REMOTE" "refs/heads/$UPSTREAM_BRANCH" | head -n 1 || true)"
REMOTE_MAIN_SHA="${REMOTE_HEAD_LINE%%[[:space:]]*}"
REMOTE_LATEST_TAG="$(
  git ls-remote --tags --refs "$REMOTE" 'v*' \
    | awk '{sub("refs/tags/", "", $2); print $2}' \
    | sort -V \
    | tail -n 1 || true
)"

echo "============================================================"
echo "  MyHongguo 移动端上游更新检查"
echo "============================================================"
echo "仓库路径             : $REPO_ROOT"
echo "当前所在分支         : $CURRENT_BRANCH"
echo "开发分支 ($MOBILE_REF): $MOBILE_SHA"
echo "移动端已同步基线     : $BASE_BEFORE_SHORT ($BASE_BEFORE_DESC)"
echo "本地 $UPSTREAM_BRANCH            : ${LOCAL_MAIN_SHA:0:7} ($LOCAL_MAIN_DESC)"
if [[ -n "$REMOTE_MAIN_SHA" ]]; then
  echo "远端 $REMOTE/$UPSTREAM_BRANCH   : ${REMOTE_MAIN_SHA:0:7} (最新 Tag: ${REMOTE_LATEST_TAG:-未知})"
else
  echo "远端 $REMOTE/$UPSTREAM_BRANCH   : 查询失败（请检查网络）"
fi
echo "------------------------------------------------------------"

# 2. 若本地 main 与远端不一致，拉取上游新代码并快进本地 main（不触碰 mobile/myhongguo）
PULLED_FROM=""
if [[ -n "$REMOTE_MAIN_SHA" && "$LOCAL_MAIN_SHA" != "$REMOTE_MAIN_SHA" ]]; then
  if [[ "$CHECK_ONLY" -eq 1 ]]; then
    echo "状态: 远端已有新版本（--check-only 模式未拉取，请去掉参数后拉取查看完整差异）。"
  else
    echo "状态: 检测到上游新提交，正在拉取 $REMOTE/$UPSTREAM_BRANCH 并更新本地 $UPSTREAM_BRANCH..."
    PULLED_FROM="$LOCAL_MAIN_SHA"
    git fetch --tags "$REMOTE" "$UPSTREAM_BRANCH"
    if [[ "$CURRENT_BRANCH" == "$UPSTREAM_BRANCH" ]]; then
      git merge --ff-only "$REMOTE/$UPSTREAM_BRANCH"
    else
      if git merge-base --is-ancestor "$LOCAL_MAIN_SHA" "refs/remotes/$REMOTE/$UPSTREAM_BRANCH"; then
        git branch -f "$UPSTREAM_BRANCH" "refs/remotes/$REMOTE/$UPSTREAM_BRANCH"
      else
        echo "错误: 本地 $UPSTREAM_BRANCH 与 $REMOTE/$UPSTREAM_BRANCH 存在分叉，已停止自动更新。" >&2
        exit 1
      fi
    fi
    LOCAL_MAIN_SHA="$(git rev-parse "$UPSTREAM_BRANCH")"
    LOCAL_MAIN_DESC="$(git describe --tags --always "$UPSTREAM_BRANCH")"
    echo "已更新本地 $UPSTREAM_BRANCH -> ${LOCAL_MAIN_SHA:0:7} ($LOCAL_MAIN_DESC)"
  fi
else
  echo "状态: 本地 $UPSTREAM_BRANCH 已与远端 $REMOTE/$UPSTREAM_BRANCH 一致。"
fi

# 确定本次差异对比区间
COMPARE_BASE="${CUSTOM_SINCE:-$BASE_BEFORE}"
COMPARE_TARGET="$UPSTREAM_BRANCH"
if [[ "$CHECK_ONLY" -eq 1 && -n "$REMOTE_MAIN_SHA" && "$LOCAL_MAIN_SHA" != "$REMOTE_MAIN_SHA" ]]; then
  echo ""
  echo "提示: 本地尚未拉取 ${REMOTE_MAIN_SHA:0:7}，以下仅基于本地 $UPSTREAM_BRANCH (${LOCAL_MAIN_SHA:0:7})。"
fi

TOTAL_COMMITS="$(git rev-list --count "${COMPARE_BASE}..${COMPARE_TARGET}")"
echo ""
echo "差异区间: $(git rev-parse --short "$COMPARE_BASE") ($(git describe --tags --always "$COMPARE_BASE")) .. $(git rev-parse --short "$COMPARE_TARGET") ($(git describe --tags --always "$COMPARE_TARGET"))"
echo "未同步上游提交总数: $TOTAL_COMMITS"

if [[ "$TOTAL_COMMITS" -eq 0 ]]; then
  if [[ "$CHECK_ONLY" -eq 1 && -n "$REMOTE_MAIN_SHA" && "$LOCAL_MAIN_SHA" != "$REMOTE_MAIN_SHA" ]]; then
    echo "（远端仍有未拉取的新提交 ${REMOTE_MAIN_SHA:0:7}，运行不带 --check-only 的脚本即可拉取并分析差异。）"
    exit 0
  fi
  echo "✅ 当前移动端分支已同步至上游最新状态，无未处理差异。"
  exit 0
fi

if [[ -n "$PULLED_FROM" ]]; then
  NEWLY_PULLED="$(git rev-list --count "${PULLED_FROM}..${COMPARE_TARGET}")"
  echo "本次新拉取提交数: $NEWLY_PULLED (${PULLED_FROM:0:7}..${COMPARE_TARGET})"
fi

# 3. 分类筛选与红果短剧（MyHongguo）相关的变更
print_section() {
  local title="$1"
  shift
  echo ""
  echo "### $title"
  local logs
  logs="$(git log --oneline "${COMPARE_BASE}..${COMPARE_TARGET}" -- "$@" || true)"
  if [[ -z "$logs" ]]; then
    echo "（无变更）"
    return
  fi
  echo "$logs"
  echo ""
  git diff --stat "${COMPARE_BASE}..${COMPARE_TARGET}" -- "$@"
}

print_section "1. 红果核心客户端与接口 (internal/hg)" "internal/hg"
print_section "2. 媒体代理与播放引擎 (internal/media)" "internal/media"

echo ""
echo "### 3. 依赖变更 (go.mod 中的 openhongguo / 关键依赖)"
if git diff "${COMPARE_BASE}..${COMPARE_TARGET}" -- go.mod | grep -q .; then
  git diff -U0 "${COMPARE_BASE}..${COMPARE_TARGET}" -- go.mod | grep -E '^[+-]' | grep -vE '^\+\+\+|^---' || true
else
  echo "（无变更）"
fi

echo ""
echo "### 4. 其他提及红果/短剧/漫剧的提交（桌面/移动端参考）"
HG_MENTIONS="$(
  git log --oneline --extended-regexp --regexp-ignore-case \
    --grep='红果|短剧|漫剧|hongguo|openhongguo|myhongguo' \
    "${COMPARE_BASE}..${COMPARE_TARGET}" || true
)"
if [[ -n "$HG_MENTIONS" ]]; then
  echo "$HG_MENTIONS"
else
  echo "（无额外提及）"
fi

echo ""
echo "### 5. 上游全部提交清单（供核对是否有遗漏）"
git log --oneline "${COMPARE_BASE}..${COMPARE_TARGET}"

if [[ "$SHOW_PATCH" -eq 1 ]]; then
  echo ""
  echo "### 6. 红果核心代码 Diff (internal/hg & go.mod)"
  git diff "${COMPARE_BASE}..${COMPARE_TARGET}" -- internal/hg go.mod
fi

echo ""
echo "------------------------------------------------------------"
echo "未对分支 $MOBILE_BRANCH 做任何修改。确认需要同步的条目后再执行移植更新。"
