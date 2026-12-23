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

콘솔에 `[폴링] 명령 조회 완료`가 출력되면 백엔드 연결에 성공한 것입니다. 프론트엔드에서 품질 담당자로 로그인하여 M01의 **가동 시작(START)** 버튼을 누르면 생산이 시작됩니다. **가동 중단(STOP)**으로 중단할 수 있습니다.

기존 M01 체결 이력이 있는데 순번 파일이 없는 경우, DB에서 `SELECT COALESCE(MAX(sequence), 0) FROM tightening_run WHERE machine_id = 'M01';`을 실행하고 결과 숫자를 `data/runtime/M01-sequence.txt`에 저장한 뒤 설비를 실행합니다.
