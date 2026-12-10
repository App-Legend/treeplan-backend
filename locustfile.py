import random

from locust import HttpUser, between, task

# 대상 주소는 실행할 때 넣는다. API는 /api 아래에 있으므로 주소 끝에 /api를 붙인다.
# 예: locust --host http://127.0.0.1:8080/api
# 팀2 k8s 외부 주소가 생기면 여기에 기본값으로 적는다.


class TreeplanUser(HttpUser):
    wait_time = between(1, 3)

    def on_start(self):
        # 게스트 토큰으로 시작한다. 가입 계정을 만들지 않는다 (게스트 사용자는 한 명당 한 번 DB에 생긴다).
        res = self.client.post("/auth/guest", name="게스트 로그인")
        if res.ok:
            token = res.json()["accessToken"]
            self.client.headers["Authorization"] = f"Bearer {token}"

        # 단어 트리를 볼 카테고리 ID를 한 번 받아 둔다.
        self.category_ids = []
        res = self.client.get("/categories", name="카테고리 목록")
        if res.ok:
            self.category_ids = [c["id"] for c in res.json()]

    # Gemini를 부르는 요청(단어 확장, 아이디어·결과 생성)과 데이터를 만드는 요청은 넣지 않는다.
    # 히스토리는 게스트에게 막혀 있어서(LOGIN_REQUIRED) 넣지 않는다.

    @task(3)
    def list_categories(self):
        self.client.get("/categories", name="카테고리 목록")

    @task(2)
    def category_words(self):
        if self.category_ids:
            category_id = random.choice(self.category_ids)
            self.client.get(f"/categories/{category_id}/words", name="카테고리 단어 트리")

    @task(1)
    def check_health(self):
        self.client.get("/common/health", name="health")
