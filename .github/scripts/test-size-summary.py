"""build/test-results/test{Small,Medium,Large}/*.xml 을 읽어 크기별 결과 표(마크다운)를 출력한다.

GitHub Actions 에서는 출력을 $GITHUB_STEP_SUMMARY 에 붙여 실행 화면 요약에 보이게 한다.
"""
import glob
import sys
import xml.etree.ElementTree as ET

SIZES = [("Small", "testSmall"), ("Medium", "testMedium"), ("Large", "testLarge")]


def count(task):
    tests = failed = skipped = 0
    for path in glob.glob(f"build/test-results/{task}/*.xml"):
        suite = ET.parse(path).getroot()
        tests += int(suite.get("tests", 0))
        failed += int(suite.get("failures", 0)) + int(suite.get("errors", 0))
        skipped += int(suite.get("skipped", 0))
    return tests, failed, skipped


def rate(tests, failed, skipped):
    ran = tests - skipped
    return f"{(ran - failed) / ran * 100:.1f}%" if ran else "-"


rows = []
total = [0, 0, 0]
for label, task in SIZES:
    t, f, s = count(task)
    total = [total[0] + t, total[1] + f, total[2] + s]
    mark = "❌" if f else ("⚪" if t == 0 else "✅")
    rows.append(f"| {mark} {label} | {t} | {f} | {s} | {rate(t, f, s)} | `{task}/index.html` |")

lines = [
    "### 테스트 크기별 결과",
    "",
    "| 크기 | 테스트 | 실패 | 건너뜀 | 성공률 | 리포트 (Artifacts) |",
    "|---|---:|---:|---:|---:|---|",
    *rows,
    f"| **합계** | **{total[0]}** | **{total[1]}** | **{total[2]}** | **{rate(*total)}** | `all/index.html` |",
]
sys.stdout.reconfigure(encoding="utf-8")
print("\n".join(lines))
