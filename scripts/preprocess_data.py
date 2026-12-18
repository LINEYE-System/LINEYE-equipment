import csv
import json
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
RAW_DIR = BASE_DIR / "data" / "raw" / "s04"
OUTPUT_DIR = BASE_DIR / "data" / "processed"


# 단계별 측정값 추출
def extract_step(step, step_no):

    functions = {
        item["name"]: item["act"]
        for item in step["tightening functions"]
    }

    return {
        "stepNo": step_no,
        "name": (
            "Tightening"
            if step["name"] == "Tightening 1.4"
            else step["name"]
        ),
        "result": step["result"],
        "torqueNm": functions.get(
            "TF Torque", functions.get("MF TorqueMin")
        ),
        "angleDeg": functions.get(
            "TF Angle", functions.get("MF AngleMin")
        ),
        "timeSec": functions.get("MFs TimeMax")
    }


# CSV 파일 읽기
with (RAW_DIR / "labels.csv").open(
    "r", encoding="utf-8-sig", newline=""
) as f:
    labels = list(csv.DictReader(f))


processed_runs = []

for label in labels:

    # CSV에 기록된 정보를 이용해 JSON 파일 찾기
    file_path = (
        RAW_DIR
        / "json"
        / label["class_value"]
        / label["file_name"]
    )

    with file_path.open("r", encoding="utf-8") as f:
        data = json.load(f)

    # 단계별 측정값 추출
    steps = [
        extract_step(step, index)
        for index, step in
        enumerate(data["tightening steps"], start=1)
    ]

    # 최종 체결 단계 찾기
    final_step = next(
        (
            step for step in steps
            if step["name"] == "Tightening"
        ),
        None
    )

    # 전처리된 체결 데이터 생성
    run = {
        "source": {
            "runId": label["run_id"],
            "fileName": label["file_name"],
            "productId": label["workpiece_id"],
            "classValue": label["class_value"],
            "scenarioCondition": label["scenario_condition"],
            "scenarioException": int(label["scenario_exception"]),
            "date": data["date"]
        },
        "measurement": {
            "position": {
                "left": "L",
                "right": "R"
            }[label["workpiece_location"]],
            "result": data["result"],
            "finalTorqueNm": (
                final_step["torqueNm"]
                if final_step else None
            ),
            "finalAngleDeg": (
                final_step["angleDeg"]
                if final_step else None
            ),
            "totalTimeSec": float(data["total time"]),
            "steps": steps
        }
    }

    processed_runs.append(run)


# 전처리된 파일 저장
OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

with (OUTPUT_DIR / "runs.json").open(
    "w", encoding="utf-8"
) as f:
    json.dump(processed_runs, f, indent=2, ensure_ascii=False)

print("전처리 완료:", len(processed_runs), "건")