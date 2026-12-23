# LINEYE-equipment

PyScrew S04 체결 실험 데이터를 기반으로 동작하는 LINEYE 가상 설비 프로그램입니다. 제품마다 L/R 체결을 수행하고, 체결 결과를 백엔드에 전송하며 서버의 START, STOP, TEST 명령을 처리합니다.

## 1. 실행 환경

- JDK 17 이상 (프로젝트 기준 Java 17)
- Python 3
- Maven Wrapper (저장소에 포함)
- IntelliJ IDEA (선택)

```powershell
git clone https://github.com/LINEYE-System/LINEYE-equipment.git
cd LINEYE-equipment
java -version
python --version
```

모든 명령은 저장소 루트에서 실행합니다. Maven이 Java 8 등 이전 JDK를 사용한다면 `JAVA_HOME`과 `PATH`를 JDK 17 이상으로 설정하고, IntelliJ에서도 Project SDK를 Java 17 이상으로 지정합니다.

## 2. 데이터 준비

원본 및 전처리 데이터는 Git에 포함되지 않습니다. 프로젝트를 새로 내려받았다면 아래 과정을 먼저 수행해야 합니다.

1. [PyScrew S04 데이터셋 (Zenodo)](https://doi.org/10.5281/zenodo.14729547)에서 `s04_variations-in-assembly-conditions-2.zip`을 다운로드합니다.
2. 압축을 풀어 아래 구조로 배치합니다.

```text
data/
└── raw/
    └── s04/
        ├── labels.csv
        └── json/
            ├── 001_control-group/
            └── ...
```

3. 전처리, 제품 풀 생성, 데이터 검증을 실행합니다.

```powershell
python scripts/preprocess_data.py
python scripts/build_pools.py data/processed/runs.json
python scripts/validate_data.py
```

다음 두 파일이 생성되어야 합니다.

- `data/processed/runs.json`: 전처리된 체결 결과
- `data/processed/pools.json`: 정상·이상 조건별 제품 풀

원본 데이터 기준 전체 체결 5,000건, 제품 2,500개, L/R 구성 오류 0건인지 확인합니다.

## 3. 빌드 및 실행 인자

```powershell
.\mvnw.cmd test
```

실행 클래스는 `com.lineye.equipment.Main`입니다. 프로그램 인자는 세 개를 순서대로 전달합니다.

| 인자 | 설명 | 기본값(인자 없이 실행 시) |
| --- | --- | --- |
| `machineId` | 설비 ID | `EQ-01` |
| `baseUrl` | 백엔드 또는 Mock 서버 주소 | `http://localhost:8081` |
| `apiKey` | 설비 API Key | `mock-key` |

인자를 생략하면 Mock 서버용 기본값으로 실행하고, 인자를 지정하는 경우 세 값을 모두 전달해야 합니다.

### IntelliJ IDEA

1. Maven 프로젝트로 열고 `Main.java`의 실행 설정을 생성합니다.
2. Working directory를 저장소 루트로 지정합니다.
3. Program arguments에 실행 인자를 입력합니다.

```text
EQ-01 http://localhost:8081 mock-key
```

### 터미널 (Windows PowerShell)

```powershell
.\mvnw.cmd compile dependency:build-classpath "-Dmdep.outputFile=target/classpath.txt"
$classpath = "target/classes;" + (Get-Content target/classpath.txt -Raw).Trim()
java -cp $classpath com.lineye.equipment.Main EQ-01 http://localhost:8081 mock-key
```

macOS/Linux에서는 다음과 같이 실행할 수 있습니다.

```bash
./mvnw compile dependency:build-classpath -Dmdep.outputFile=target/classpath.txt
java -cp "target/classes:$(cat target/classpath.txt)" com.lineye.equipment.Main EQ-01 http://localhost:8081 mock-key
```

설비는 처음에 `STOPPED` 상태로 실행되며, START 명령을 받은 후 생산을 시작합니다.

## 4. Mock 서버로 단독 실행

백엔드 없이 가상 설비의 생산·제어 및 통신을 확인할 수 있습니다.

### Mock 서버 실행

별도 터미널을 열어 실행합니다.

```powershell
python scripts/mock_server.py
```

서버는 `http://localhost:8081`에서 대기합니다. 위의 IntelliJ 또는 터미널 실행 방법으로 설비를 실행합니다.

### 명령 전송 (PowerShell)

START — 정상 생산을 시작합니다.

```powershell
Invoke-RestMethod -Uri http://localhost:8081/mock/commands -Method Post -ContentType "application/json" -Body '{"command":"START"}'
```

STOP — 진행 중인 제품의 체결을 완료한 뒤 생산을 중단합니다.

```powershell
Invoke-RestMethod -Uri http://localhost:8081/mock/commands -Method Post -ContentType "application/json" -Body '{"command":"STOP"}'
```

TEST — 정지 상태에서 지정한 수량만 시험 체결합니다. 수량은 L/R 쌍을 고려해 양의 짝수로 지정하며, 기본값은 체결 10건(제품 5개)입니다.

```powershell
Invoke-RestMethod -Uri http://localhost:8081/mock/commands -Method Post -ContentType "application/json" -Body '{"command":"TEST","targetCount":10}'
```

Mock 서버 상태 조회:

```powershell
Invoke-RestMethod http://localhost:8081/mock/state
```

설비 콘솔에서 ACK 전송, 체결 결과 전송 및 시험 생산 완료 로그를 확인할 수 있습니다. Mock 서버는 단일 설비용이며 시험 자동 종료 시 상태를 별도로 갱신하지 않으므로, 시험 완료 여부는 설비 로그로 확인합니다.

## 5. 실제 백엔드 연동

1. [LINEYE-BE](https://github.com/LINEYE-System/LINEYE-BE)의 README에 따라 백엔드와 DB를 실행합니다.
2. 백엔드에 등록된 설비 ID(예: `M01`)와 해당 설비의 API Key를 준비합니다.

   로컬 환경에서는 백엔드 프로젝트 루트에서 아래 명령으로 M01의 API Key를 발급할 수 있습니다.

   ```powershell
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.arguments=--equipment.api-key.register-machine-id=M01"
   ```

   출력된 키를 보관합니다. 이 발급 옵션을 다시 실행하면 기존 키가 교체되므로 필요한 경우에만 사용합니다.

3. 기존 DB에 체결 결과가 있고 해당 설비의 로컬 순번 파일이 없다면, DB의 마지막 순번을 확인한 뒤 최초 실행 전에 `data/runtime/<machineId>-sequence.txt`에 그 값을 저장합니다. 이 파일이 이미 존재하거나 미전송 결과가 남아 있다면 임의로 덮어쓰지 않습니다.

   ```sql
   SELECT COALESCE(MAX(sequence), 0) AS last_sequence
   FROM tightening_run WHERE machine_id = 'M01';
   ```

   백엔드 명령 등록에 필요한 현재 설비 version도 확인합니다.

   ```sql
   SELECT id, reported_state, version FROM machine WHERE id = 'M01';
   ```

4. 설비 프로그램의 Program arguments를 실제 백엔드 주소와 API Key로 변경합니다.

   ```text
   M01 http://localhost:8080 <M01_API_KEY>
   ```

5. 설비에서 명령 조회가 성공하는지 확인하고, 품질관리 권한으로 백엔드의 설비 제어 API(A32)에 현재 version과 함께 START 명령을 등록합니다.
6. 백엔드에 체결 결과가 저장되는지 확인한 후 STOP 명령으로 중단합니다. 실제 백엔드 API 및 지원 명령은 LINEYE-BE의 현재 구현 범위에 따릅니다.

| API | 용도 |
| --- | --- |
| `POST /api/v1/machines/{id}/commands` | 백엔드에서 제어 명령 등록(품질관리 권한) |
| `GET /api/v1/ingest/commands?machineId={id}` | 설비 명령 조회 |
| `POST /api/v1/ingest/commands/{id}/ack` | 명령 처리 결과 전송 |
| `POST /api/v1/ingest/runs` | 체결 결과 전송 |

설비 요청에는 `X-API-Key` 헤더가 포함됩니다. 실제 키는 코드나 Git에 올리지 않습니다.

## 6. 로컬 실행 데이터

설비마다 실행 데이터가 별도로 저장됩니다.

```text
data/runtime/
├── M01-sequence.txt
├── M01-commands.json
└── pending/
    └── M01/
        └── <eventId>.json
```

- `<machineId>-sequence.txt`: 체결 작업 순번
- `<machineId>-commands.json`: 처리한 명령과 ACK 기록
- `pending/<machineId>/`: 전송 성공 전까지 보관하는 체결 결과

체결 결과 전송에 실패하면 저장된 결과를 기존 eventId와 sequence로 재전송합니다. 성공 응답(HTTP 200 또는 201)이 확인되면 해당 전송 대기 파일을 삭제합니다. 프로그램을 재시작해도 기존 명령 처리 기록을 복원하며, 설비의 가동 상태는 STOPPED로 시작합니다.

같은 백엔드에 여러 설비를 연결할 때는 설비 ID와 API Key를 각 실행에서 다르게 설정합니다. 같은 설비 ID로 프로그램을 동시에 실행하지 않습니다.

## 참고

- [실제 백엔드 연동 및 장애 복구 테스트](docs/backend-integration-test.md)
- [HTTP 통신 장애 재현 결과](docs/http-failure-test.md)
- [체결 결과 로컬 저장 및 재전송 테스트](docs/pending-run-retry-test.md)
