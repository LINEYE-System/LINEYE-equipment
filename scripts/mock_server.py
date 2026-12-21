from http.server import HTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse
import json
import uuid

pending_commands = []
processed_commands = {}
machine_state = "STOPPED"


class MockHandler(BaseHTTPRequestHandler):

    def respond(self, status, data):
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        self.wfile.write(json.dumps(data).encode("utf-8"))

    def do_GET(self):

        path = urlparse(self.path).path

        # Equipment의 명령 조회
        if path == "/api/v1/ingest/commands":
            self.respond(200, {
                "pendingCommands": pending_commands
            })

        # 테스트용 상태 조회
        elif path == "/mock/state":
            self.respond(200, {
                "state": machine_state,
                "pendingCommands": pending_commands
            })

        else:
            self.send_error(404)

    def do_POST(self):

        global machine_state

        length = int(self.headers["Content-Length"])
        data = json.loads(self.rfile.read(length))

        # 테스트용 명령 등록
        if self.path == "/mock/commands":

            if pending_commands:
                self.respond(409, {
                    "message": "처리 중인 명령이 있습니다."
                })
                return

            command = {
                "commandId": str(uuid.uuid4()),
                "command": data["command"]
            }

            if command["command"] == "TEST":
                command["testSessionId"] = str(uuid.uuid4())
                command["targetCount"] = data.get("targetCount", 10)

            pending_commands.append(command)

            print("명령 등록:", command)

            self.respond(202, command)

        # 체결 결과 수신
        elif self.path == "/api/v1/ingest/runs":

            print("체결 결과 수신:",
                  data["productId"],
                  data["position"],
                  data["result"])

            self.respond(201, {
                "runId": data["eventId"],
                "productId": data["productId"],
                "spcStatus": "NOT_EVALUATED",
                "alertIds": []
            })

        # ACK 수신
        elif (self.path.startswith("/api/v1/ingest/commands/")
              and self.path.endswith("/ack")):

            command_id = self.path.split("/")[-2]

            # 이미 처리한 ACK 확인
            if command_id in processed_commands:
                if processed_commands[command_id] == data:
                    self.respond(200, data)
                else:
                    self.respond(409, {"message": "ACK 충돌"})
                return

            command = next(
                (c for c in pending_commands
                 if c["commandId"] == command_id),
                None
            )

            if command is None:
                self.send_error(404)
                return

            pending_commands.remove(command)
            processed_commands[command_id] = data

            if data["status"] == "APPLIED":
                machine_state = data["reportedState"]

            print("ACK 수신:", data)
            print("현재 설비 상태:", machine_state)

            self.respond(200, data)

        else:
            self.send_error(404)


server = HTTPServer(("127.0.0.1", 8081), MockHandler)

print("Mock 서버 실행: http://localhost:8081")
server.serve_forever()