import requests
from locust import HttpUser, between, events, task

HOST = "https://daelim.minq.live/example"
LOAD_ID = "test"
LOAD_PW = "test"


@events.test_start.add_listener
def sign_up(environment, **kwargs):
    # 시작할 때 부하 테스트 계정을 한 번 만든다. 이미 있으면 409가 오고 그대로 로그인한다.
    requests.post(
        f"{environment.host or HOST}/app/user/sign-up",
        json={"id": LOAD_ID, "pw": LOAD_PW, "email": "test@example.com", "name": "부하 테스트", "birth": "2000-01-01"},
        timeout=10,
    )


class FeedReader(HttpUser):
    host = HOST
    wait_time = between(1, 3)

    def on_start(self):
        res = self.client.post("/app/user/login", json={"id": LOAD_ID, "pw": LOAD_PW}, name="로그인")
        if res.ok:
            token = res.json()["accessToken"]
            self.client.headers["Authorization"] = f"Bearer {token}"

    @task(3)
    def read_feed(self):
        self.client.get("/app/posts?limit=20", name="피드 목록")

    @task(1)
    def check_health(self):
        self.client.get("/common/health", name="health")
