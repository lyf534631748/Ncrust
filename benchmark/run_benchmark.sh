#!/usr/bin/env bash
# 测量已安装的非 debuggable、profileable 应用。不安装、卸载或清理被测应用。
# 用法：ANDROID_SERIAL=<设备号> benchmark/run_benchmark.sh [startup|scroll|expand|all]
# expand / all 需要 NCRUST_BENCHMARK_SONG_TITLE（当前暂停曲目的完整标题）；
# NCRUST_BENCHMARK_LOCALE 可选 zh-CN（默认）或 en-US。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PACKAGE="com.takahashirinta.ncrust"
BENCH_PKG="$PACKAGE.benchmark"
BENCH_APK="$ROOT/benchmark/build/outputs/apk/benchmark/benchmark-benchmark.apk"
TARGET="${1:-all}"

case "$TARGET" in
  startup|scroll) ;;
  expand|all)
    : "${NCRUST_BENCHMARK_SONG_TITLE:?请设置为被测应用中当前暂停曲目的完整标题}"
    case "${NCRUST_BENCHMARK_LOCALE:-zh-CN}" in
      zh-CN|en-US) ;;
      *) printf '%s\n' 'NCRUST_BENCHMARK_LOCALE 仅支持 zh-CN 和 en-US。' >&2; exit 2 ;;
    esac
    ;;
  *) printf '用法：%s [startup|scroll|expand|all]\n' "$0" >&2; exit 2 ;;
esac
: "${ANDROID_SERIAL:?请显式指定测试设备号}"
ADB=("${ADB_BINARY:-adb}" -s "$ANDROID_SERIAL")

if ! "${ADB[@]}" shell pm path "$PACKAGE" | grep -q '^package:'; then
  printf '%s\n' '请先在指定设备安装非 debuggable、profileable 的 Ncrust。脚本不会替换被测应用。' >&2
  exit 1
fi

"$ROOT/gradlew" -p "$ROOT" :benchmark:assembleBenchmark --console=plain -q
"${ADB[@]}" install -r -t "$BENCH_APK"

run() {
  local class="$1" arg command output
  local quote="'" escaped_quote="'\\''"
  shift
  # ADB 会将 shell 参数拼成一条设备命令，需要保留曲名中的空格和引号。
  command='am instrument -w'
  for arg in -e class "$BENCH_PKG.$class" "$@" "$BENCH_PKG/androidx.test.runner.AndroidJUnitRunner"; do
    command+=" '${arg//"$quote"/$escaped_quote}'"
  done
  if ! output="$("${ADB[@]}" shell "$command" 2>&1)"; then
    printf '%s\n' "$output" >&2
    return 1
  fi
  printf '%s\n' "$output"
  # am instrument 即使 JUnit 失败也可能返回 0。
  grep -Eq '^OK \([1-9][0-9]* tests?\)[[:space:]]*$' <<< "$output"
}

startup() (
  local_keys=(window_animation_scale transition_animation_scale animator_duration_scale)
  original=()
  for key in "${local_keys[@]}"; do
    original+=("$("${ADB[@]}" shell settings get global "$key" | tr -d '\r')")
  done
  restore_animations() {
    local i failed=0
    for i in "${!local_keys[@]}"; do
      if [[ "${original[i]}" == null ]]; then
        "${ADB[@]}" shell settings delete global "${local_keys[i]}" >/dev/null || failed=1
      else
        "${ADB[@]}" shell settings put global "${local_keys[i]}" "${original[i]}" >/dev/null || failed=1
      fi
    done
    if (( failed )); then
      printf '%s\n' '未能还原所有系统动画比例，请检查设备连接。' >&2
      return 1
    fi
  }
  trap 'status=$?; restore_animations || status=1; exit "$status"' EXIT
  for key in "${local_keys[@]}"; do
    "${ADB[@]}" shell settings put global "$key" 0
  done
  run StartupBenchmark
)

expand() {
  run ExpandPlayerBenchmark \
    -e androidx.benchmark.compilation.enabled false \
    -e ncrust.benchmark.songTitle "$NCRUST_BENCHMARK_SONG_TITLE" \
    -e ncrust.benchmark.locale "${NCRUST_BENCHMARK_LOCALE:-zh-CN}"
}

case "$TARGET" in
  startup) startup ;;
  scroll) run HomeScrollBenchmark ;;
  expand) expand ;;
  all) startup; run HomeScrollBenchmark; expand ;;
esac
