import json
from pathlib import Path
from collections import Counter

# 프로젝트 최상위 경로
BASE_DIR = Path(__file__).resolve().parent.parent

# 원본 JSON 디렉터리
DATA_DIR = BASE_DIR / "data" / "raw" / "s04" / "json"

# 모든 JSON 파일 찾기
files = list(DATA_DIR.rglob("*.json"))

result_counts = Counter()
step_counts = Counter()
step_sequences = Counter()

for file in files:
    with file.open("r", encoding="utf-8") as f:
        data = json.load(f)

    # 장비 판정
    result = data["result"]
    result_counts[result] += 1

    # 체결 단계
    steps = data["tightening steps"]
    step_counts[len(steps)] += 1

    # 수행한 단계 이름
    names = tuple(step["name"] for step in steps)
    step_sequences[names] += 1

print("전체 파일 개수:", len(files))

print("\n장비 판정별 개수")
for result, count in result_counts.items():
    print(result, count)

print("\n체결 단계 수별 개수")
for step, count in sorted(step_counts.items()):
    print(step, count)

print("\n체결 단계별 순서")
for sequence, count in step_sequences.items():
    print(sequence, count)