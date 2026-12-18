import json
import sys
from pathlib import Path
from collections import defaultdict

input_path = Path(sys.argv[1])
output_path = input_path.parent / "pools.json"

with open(input_path, encoding="utf-8") as f:
    runs = json.load(f)

products = defaultdict(list)
pools = defaultdict(list)

reserve_count = 0
excluded_count = 0

# 같은 제품의 왼쪽, 오른쪽 체결 데이터 묶기
for run in runs:
    product_id = str(run["source"]["productId"])
    products[product_id].append(run)

# 제품 단위로 정상·이상 조건 분류
for product_id, records in products.items():

    if len(records) != 2:
        excluded_count += 1
        continue

    sources = [r["source"] for r in records]

    classes = {s["classValue"] for s in sources}
    conditions = {s["scenarioCondition"] for s in sources}

    # 실험 예외 데이터 제외
    if any(int(s["scenarioException"]) != 0 for s in sources):
        excluded_count += 1
        continue

    if len(classes) != 1:
        excluded_count += 1
        continue

    class_value = next(iter(classes))

    # 001 대조군
    if class_value.startswith("001"):
        pools["NORMAL"].append(product_id)

    # 서로 다른 실험 조건이 섞인 경우 제외
    elif len(conditions) != 1:
        excluded_count += 1

    # 나머지 정상 조건은 보존
    elif conditions == {"normal"}:
        reserve_count += 1

    # 이상 조건별로 분류
    elif conditions == {"faulty"}:
        pools[class_value].append(product_id)

    else:
        excluded_count += 1

# 결과 저장
with open(output_path, "w", encoding="utf-8") as f:
    json.dump(pools, f, indent=2, ensure_ascii=False)

# 결과 출력
for name, ids in pools.items():
    print(f"{name}: {len(ids)}개 제품")

print(f"추가 정상: {reserve_count}")
print(f"제외: {excluded_count}")
print(f"저장 완료: {output_path}")