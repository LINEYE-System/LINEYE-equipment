# 8대 동시 실행 코드 흐름

## 1. 프로그램을 켜면 누가 무엇을 호출하나

IntelliJ에서 Main을 실행하고 인자로 `config/equipment.local.json`을 주었다고 가정합니다.

```text
JVM이 Main.main(args) 호출                 ← 메인 스레드
  ├─ SimulatorConfig.load(args[0])          ← JSON 설정 읽기
  ├─ new RunRepository(...)                ← 전처리한 측정 데이터 한 번 읽기
  ├─ new EquipmentFleet(config, repository)
  │    ├─ new EquipmentRunner(M01, ...)
  │    ├─ new EquipmentRunner(M02, ...)
  │    └─ ... M08까지
  ├─ fleet.start()                         ← 여덟 제어 작업을 실행기에 제출
  └─ fleet.awaitTermination(...)           ← 실행이 끝날 때까지 대기
```

`new EquipmentRunner(...)`만으로 반복문이 실행되지는 않습니다. 생성자는 설비 객체와 파일 저장소, 실행기를 준비합니다. `fleet.start()`에서 `controls.submit(runner)`를 호출해야 실행기가 작업 스레드에서 `runner.run()`을 호출합니다. 이 시점부터 여덟 설비의 반복문이 별도로 실행됩니다.

메인 스레드는 더 이상 M01의 명령을 직접 조회하지 않습니다. 시작 준비와 종료 대기를 담당합니다. 기존 Main 안의 제어 반복문을 `EquipmentRunner.run()`으로 옮겼기 때문에 같은 로직을 여덟 번 사용할 수 있습니다.

## 2. 설정을 왜 객체로 읽나

`SimulatorConfig`는 백엔드 주소, 저장 루트와 설비 목록을 보관합니다. `EquipmentConfig` 한 개는 설비 한 대의 ID, API Key와 최초 순번을 보관합니다.

`machines`의 M01 설정으로 만든 Runner는 M01 Key로 요청합니다. M02 Runner는 M02 Key로 요청합니다. 하나의 공유 Key 필드를 계속 바꾸는 방식이 아니므로 동시에 요청해도 서로의 키를 덮어쓰지 않습니다.

시작할 때 빈 키, 잘못된 ID, 같은 파일 안의 중복 ID를 검사합니다. 중복 ID를 허용하면 서로 다른 Runner가 같은 순번 파일에 쓰게 되기 때문입니다.

`initialSequence`는 순번 파일이 없는 첫 실행을 위한 값입니다. 파일이 이미 있으면 `SequenceStore`가 그 파일의 마지막 번호를 읽습니다. 프로그램을 다시 켰다고 0부터 시작하면 DB에 이미 있는 번호와 충돌하기 때문입니다.

## 3. 스레드는 어떤 기준으로 나뉘나

`ExecutorService`는 제출받은 작업을 자기 작업 스레드에서 실행하는 객체입니다. **어느 파일에 코드를 적었는지가 아니라, 어느 실행기에 작업을 제출했는지가 실행 스레드를 결정합니다.**

`EquipmentFleet`는 설비 수만큼 제어 스레드를 준비합니다. 제어 작업 하나가 M01 Runner의 `run()` 반복문 전체를 실행합니다. 이 반복문은 계속 살아 있으므로 제어 스레드가 하나뿐이면 M02 작업은 실행 기회를 얻지 못합니다. 그래서 여덟 대에는 여덟 제어 스레드를 둡니다.

각 Runner 안에는 생산용과 전송용 실행기도 하나씩 있습니다.

| 실행 위치 | 실행하는 코드 | 나눈 이유 |
| --- | --- | --- |
| 메인 스레드 | 설정 읽기, Fleet 생성·시작, 종료 대기 | 프로그램 전체를 준비하고 정리하기 위해 |
| M01 제어 작업 | `EquipmentRunner.run()`, 명령 GET, 상태 변경, ACK | M01 명령을 계속 확인하기 위해 |
| M01-production | `VirtualEquipment.runProduct()` | 체결 중 기다리는 시간이 명령 조회를 막지 않도록 |
| M01-send | `VirtualEquipment.sendPendingRuns()` | 서버의 결과 전송 응답을 기다려도 제어와 생산이 진행되도록 |

M02~M08에도 같은 구성의 작업이 있습니다. 생산 스레드는 실제 생산 작업을 제출할 때 만들어집니다. HTTP 클라이언트가 내부적으로 사용하는 스레드는 이 표와 별개입니다.

제어 코드에서 `productionExecutor.submit(() -> equipment.runProduct())`를 실행하면 제어 스레드가 제품을 직접 만드는 것이 아닙니다. 작업을 생산 실행기에 맡기고 다음 코드로 진행합니다. 반면 그냥 `equipment.runProduct()`를 호출하면 호출한 제어 스레드가 그 메서드를 끝까지 실행합니다.

`controls.shutdown()`은 이미 제출된 여덟 작업을 중단하지 않습니다. 추가 제출을 막습니다. 실제 종료는 `requestStop()`으로 반복문을 끝내고 생산·전송 실행기를 정리하는 별도 과정입니다.

## 4. 처음에는 왜 생산하지 않나

`VirtualEquipment`의 초기 `state`는 `STOPPED`입니다. Runner는 명령을 조회하고 미전송 결과가 있는지 확인하지만 `equipment.isRunning()`이 false여서 새 생산을 제출하지 않습니다.

미전송 결과 확인은 STOPPED여도 계속합니다. 이전 실행에서 못 보낸 결과는 지금 생산을 시작하지 않아도 서버로 보내야 하기 때문입니다.

## 5. M01에 START를 보낸 예시

1. 프론트가 백엔드에 M01 START를 등록합니다.
2. M01 제어 작업이 `getCommands("M01")`로 그 명령을 받습니다.
3. `processedCommands`에 같은 commandId가 없다면 `applyAndAcknowledge()`를 호출합니다.
4. `executeCommand()`가 M01 객체의 `state`를 RUNNING으로 바꾸고 ACK 객체를 만듭니다.
5. ACK를 M01 명령 파일에 저장하고 서버에 보냅니다. 서버가 다시 같은 명령을 주면 상태 변경을 반복하지 않고 저장한 ACK를 보냅니다.
6. 반복문 아래에서 `isRunning()`이 true이고 진행 중인 제품이 없음을 확인합니다.
7. 생산 실행기에 `runProduct()`를 제출합니다. M01-production이 L 체결 후 R 체결을 수행합니다.
8. 각 체결이 끝나면 M01 순번을 증가시키고 `pending/M01`에 결과 JSON을 저장합니다.
9. M01-send가 저장된 JSON을 순번대로 보내고, 성공 응답을 받은 파일만 삭제합니다.

M02 제어 작업은 이 과정에 기다려 주지 않습니다. 자기 ID로 조회하고 자기 명령만 처리합니다.

## 6. Future는 왜 필요한가

`submit()`은 맡긴 작업의 상태를 확인할 `Future`를 반환합니다. `productionFuture`는 현재 제품 작업의 확인표입니다.

| 값/상태 | 제어 코드가 해석하는 의미 |
| --- | --- |
| `null` | 아직 제출하지 않았거나, 완료 처리를 끝내서 다음 제품을 제출할 수 있음 |
| `null`이 아니고 `isDone()` false | 현재 제품 작업이 진행 중 |
| `isDone()` true | 작업이 끝남. `get()`으로 정상 종료인지 예외인지 확인해야 함 |

매 반복마다 `get()`부터 호출하면 제품이 끝날 때까지 제어 스레드가 기다립니다. 먼저 `isDone()`을 검사하고 끝난 작업에 대해서만 `get()`을 호출하므로 생산 중에도 조회를 계속할 수 있습니다. 확인을 마친 뒤 `null`로 바꾸어야 다음 제품을 제출할 수 있습니다.

## 7. L 체결 중 M01 STOP이 들어온 예시

```text
M01 제어 작업                   M01 생산 작업
START 적용                      제품 A의 L 체결
명령 조회                       L 완료·저장
STOP 수신 → pendingStop 보관     제품 A의 R 체결
조회 계속, 새 제품 제출 금지      R 완료·저장, 작업 종료
Future 완료 확인
STOP 적용 → STOPPED
중단 성공 ACK 전송
```

STOP을 받았을 때 `productionFuture != null`이면 현재 작업이 있다고 보고 `pendingStop`에 보관합니다. 그 뒤 `continue`는 **현재 STOP을 즉시 적용하는 아래 코드로 내려가지 않도록** 명령 목록의 다음 항목으로 넘어갑니다. 반복문 전체를 종료하거나 생산 스레드를 멈추는 문장이 아닙니다.

`pendingStop == null`이 새 생산의 조건이므로 STOP을 보관한 순간부터 다음 제품 제출은 금지됩니다. 현재 제품 Future를 완료 처리해 `null`로 만든 다음에만 `executeCommand(STOP)`을 호출합니다. 따라서 R 체결이 끝난 후 STOPPED ACK를 만듭니다.

중단 성공 ACK는 체결 완료를 뜻합니다. 별도 전송 작업의 모든 결과가 서버에 저장되었다는 보장은 아닙니다. 네트워크가 느리면 남은 JSON은 STOPPED 상태에서도 계속 재전송합니다.

M01의 `pendingStop`, `productionFuture`, `state`는 M01 Runner와 설비 객체의 값입니다. M02는 별도 객체의 값을 보므로 M01 STOP이 다른 일곱 대를 멈추지 않습니다.

## 8. 서버가 꺼지면

명령 조회 실패는 해당 Runner 안에서 IOException으로 잡습니다. 잠시 기다렸다가 다음 조회로 넘어가며 프로그램 전체를 종료하지 않습니다. 진행 중인 제품은 생산 스레드에서 마치고 JSON을 남깁니다. 조회 실패의 `continue` 때문에 해당 반복의 새 생산 제출에는 도달하지 않아 이후 제품은 시작하지 않습니다.

결과 전송 실패도 Future의 예외를 확인하고 다음 주기에 다시 작업을 제출합니다. 실패한 파일은 삭제하지 않았으므로 같은 eventId와 순번의 요청을 다시 보냅니다. 서버가 복구되면 여덟 대의 전송 작업이 각각 자기 폴더의 결과를 보냅니다.

이 설명은 통신 오류 처리입니다. 디스크 쓰기 실패, 프로세스 강제 종료 시의 데이터 내구성까지 새로 해결한 것은 아닙니다. 프로그램 종료와 설비 STOP 명령도 서로 다른 동작입니다.
