# LINEYE-equipment

PyScrew S04 데이터를 이용해 나사 체결 결과를 LINEYE 백엔드에 전송하는 가상 설비입니다.

준비물: JDK 17, Python 3, [LINEYE-BE](https://github.com/LINEYE-System/LINEYE-BE).

## 1. 데이터 다운로드 및 전처리 (최초 1회)

1. **[S04 데이터 ZIP 다운로드 (61.1 MB)](https://zenodo.org/records/23853641/files/s04_variations-in-assembly-conditions-2.zip?download=1)**

   [Zenodo 페이지](https://zenodo.org/records/23853641)에서 직접 받을 경우 **Files** 목록에서 `s04_variations-in-assembly-conditions-2.zip` 오른쪽의 **Download**를 누릅니다.

2. LINEYE-equipment 프로젝트에 `data/raw/s04` 폴더를 만들고, ZIP 파일의 내용을 그 안에 풀어 주세요. 다음과 같은 경로가 되어야 합니다.

   ```text
   LINEYE-equipment/
   └── data/
       └── raw/
           └── s04/
               ├── labels.csv
               └── json/
                   ├── 001_control-group/
                   └── ...
   ```

3. 프로젝트 루트에서 다음 두 명령을 실행합니다.

   ```powershell
   python scripts/preprocess_data.py
   python scripts/build_pools.py data/processed/runs.json
   ```

   `전처리 완료: 5000 건`이 출력되고 `data/processed/runs.json`, `data/processed/pools.json`이 생성되면 준비 완료입니다.

## 2. 백엔드 및 API Key 준비

[백엔드 실행 방법](https://github.com/LINEYE-System/LINEYE-BE#로컬-실행-방법)에 따라 DB를 실행합니다. 기존 M01 API Key가 있다면 백엔드도 정상 실행하면 됩니다.

키가 없다면 **백엔드 프로젝트 루트**에서 아래 명령으로 백엔드를 실행하고 M01의 API Key를 발급받습니다. 백엔드가 이미 실행 중이면 종료한 뒤 실행해 주세요.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.arguments=--equipment.api-key.register-machine-id=M01"
```

콘솔의 `API Key:` 뒤에 출력된 키를 복사합니다. 위 명령으로 다시 발급하면 기존 키가 교체됩니다. 기본 백엔드 주소는 `http://localhost:8080`입니다.

## 3. 설비 실행

IntelliJ에서 [Main.java](src/main/java/com/lineye/equipment/Main.java)의 Run 설정을 열고 다음 값을 입력한 뒤 실행합니다.

- Working directory: LINEYE-equipment 프로젝트 루트
- Program arguments: 아래 예시의 `YOUR_API_KEY`를 발급받은 M01의 키로 변경

```text
M01 http://localhost:8080 YOUR_API_KEY
```

터미널에서 실행할 경우 프로젝트 루트에서 다음 한 줄을 실행합니다.

```powershell
.\mvnw.cmd compile exec:java "-Dexec.mainClass=com.lineye.equipment.Main" "-Dexec.args=M01 http://localhost:8080 YOUR_API_KEY"
```

콘솔에 `[M01] 명령 조회 연결 완료`가 출력되면 백엔드 연결에 성공한 것입니다. 프론트엔드에서 품질 담당자로 로그인하여 M01의 **가동 시작(START)** 버튼을 누르면 생산이 시작됩니다. **가동 중단(STOP)**으로 중단할 수 있습니다.

기존 M01 체결 이력이 있는데 순번 파일이 없는 경우, DB에서 `SELECT COALESCE(MAX(sequence), 0) FROM tightening_run WHERE machine_id = 'M01';`을 실행하고 결과 숫자를 `data/runtime/M01-sequence.txt`에 저장한 뒤 설비를 실행합니다.

## 4. M01~M08을 한 프로그램에서 실행

### 설비별 키와 순번 준비

백엔드 DB에 M01~M08이 등록되어 있어야 합니다. 각 설비의 기존 API Key를 사용합니다. M01 키만 있고 M02~M08 키가 없다면, 일괄 등록을 지원하는 백엔드 코드에서 아래 명령을 한 번 실행합니다. 기존 백엔드는 먼저 종료하고 **백엔드 프로젝트 루트**에서 실행합니다.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.arguments=--equipment.api-key.register-machine-id=M02,M03,M04,M05,M06,M07,M08"
```

설비별로 출력된 원본 키를 같은 ID의 설정에 적습니다. 발급 후 백엔드는 계속 사용할 수 있습니다. 이후 재시작할 때는 등록 인자 없이 실행합니다. 등록 명령을 다시 실행하면 지정한 설비들의 키가 교체됩니다. 일부 설비만 키가 필요하다면 목록에 해당 ID만 넣습니다.

설비 프로젝트 루트에서 설정 예시를 복사합니다.

```powershell
Copy-Item config/equipment.example.json config/equipment.local.json
```

`config/equipment.local.json`의 `baseUrl`과 M01~M08의 `apiKey`를 실제 값으로 바꿉니다. 이 파일은 Git에서 제외됩니다. 예시 파일에는 실제 키를 적지 않습니다.

`initialSequence`는 **해당 설비의 순번 파일이 없을 때만 사용하는 마지막 순번**입니다. 예를 들어 900131을 지정하면 다음 결과가 900132입니다. 이미 `data/runtime/M01-sequence.txt`가 있으면 파일의 순번을 사용하며 설정 값으로 덮어쓰지 않습니다. DB 이력도 로컬 파일도 없는 새 설비는 0으로 둡니다.

기존 DB를 사용하는데 순번 파일이 없는 설비는, 백엔드 프로젝트 루트에서 아래 조회 결과를 확인하고 해당 `initialSequence`에 적습니다. 실행 중인 동일 설비가 없어야 합니다.

```powershell
docker compose exec -T mysql mysql -u lineye -plineye lineye -e "SELECT m.id, COALESCE(MAX(r.sequence), 0) AS max_sequence FROM machine m LEFT JOIN tightening_run r ON r.machine_id = m.id GROUP BY m.id ORDER BY m.id;"
```

### 실행

기존에 따로 켜 둔 M01~M08 프로그램을 종료한 뒤 실행합니다. IntelliJ Run 설정은 다음과 같습니다.

- Main class: `com.lineye.equipment.Main`
- Working directory: LINEYE-equipment 프로젝트 루트
- Program arguments: `config/equipment.local.json`

터미널에서는 다음 명령을 사용합니다.

```powershell
.\mvnw.cmd compile exec:java "-Dexec.mainClass=com.lineye.equipment.Main" "-Dexec.args=config/equipment.local.json"
```

설정에 적힌 여덟 대가 각자 폴링합니다. 처음에는 모두 정지 상태이며 프론트에서 설비별 START를 내려야 생산합니다. M01에 STOP을 보내면 현재 제품의 L/R 체결을 완료하고 STOPPED ACK를 보내며, M02~M08은 계속 동작합니다.

### 상태와 파일 분리

| 항목 | M01 예시 | M02 예시 |
| --- | --- | --- |
| 조회·명령 처리 | M01 전용 제어 작업 | M02 전용 제어 작업 |
| 생산 작업 | M01-production | M02-production |
| 결과 전송 | M01-send | M02-send |
| 마지막 순번 | `data/runtime/M01-sequence.txt` | `data/runtime/M02-sequence.txt` |
| 처리한 명령 ACK | `data/runtime/M01-commands.json` | `data/runtime/M02-commands.json` |
| 미전송 결과 | `data/runtime/pending/M01/*.json` | `data/runtime/pending/M02/*.json` |

전처리한 원본 측정 데이터만 함께 읽습니다. 설비 상태, API Key, 작업 완료 여부와 저장 경로는 각 설비가 따로 보관합니다. 한 설비의 조회 실패가 다른 설비의 반복문을 막지 않습니다. 기존 정책대로 조회에 실패한 설비는 진행 중인 제품을 마친 뒤 새 제품 시작을 보류하고, 서버 복구 후 결과 재전송과 생산을 재개합니다.

같은 설정 안의 중복 ID는 시작 전에 거부합니다. 별도 프로그램에서 같은 ID를 중복 실행하는 것을 막는 기능은 포함하지 않습니다.

## 5. 구현 흐름과 테스트

- [처음 실행부터 START·STOP까지 코드 설명](docs/multi-machine-flow.md)
- [8대 동시 실행 테스트 결과](docs/multi-machine-test.md)
- 자동 테스트: `.\mvnw.cmd test`
