import json
from pathlib import Path
from collections import Counter, defaultdict

BASE_DIR = Path(__file__).resolve().parent.parent
DATA_PATH = BASE_DIR / "data" / "processed" / "runs.json"

with DATA_PATH.open("r", encoding="utf-8") as f:
    runs = json.load(f)

result_counts = Counter()
position_counts = Counter()
step_counts = Counter()

products = defaultdict(list)

missing_final_count = 0
missing_step_time_count = 0

for run in runs:

    source = run["source"]
    measurement = run["measurement"]
    steps = measurement["steps"]

    # 장비 판정 집계
    result_counts[measurement["result"]] += 1

    # 나사 위치 집계
    position_counts[measurement["position"]] += 1

    # 체결 단계 수 집계
    step_counts[len(steps)] += 1

    # 부품 ID별 체결 데이터 묶기
    products[source["productId"]].append(run)

    # 최종 체결 측정값 결측 검사
    if measurement["finalTorqueNm"] is None:
        missing_final_count += 1

    # 단계별 시간 결측 검사
    for step in steps:
        if step["timeSec"] is None:
            missing_step_time_count += 1

# 좌우 체결 데이터 검증
invalid_products = []

for product_id, product_runs in products.items():

    positions = sorted(
        run["measurement"]["position"]
        for run in product_runs
    )

    if positions != ["L", "R"]:
        invalid_products.append(product_id)

print("전체 체결:", len(runs))
print("장비 판정:", dict(result_counts))
print("체결 위치:", dict(position_counts))
print("단계별 개수:", dict(step_counts))
print("전체 부품:", len(products))
print("최종 토크 결측:", missing_final_count)
print("단계 시간 결측:", missing_step_time_count)
print("좌우 체결 구성 오류:", len(invalid_products))