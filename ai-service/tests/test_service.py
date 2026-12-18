from fastapi.testclient import TestClient

from app.main import app
from app.models import detect, forecast

client = TestClient(app)
KEY = {"X-Internal-Key": "dev-internal-key"}


def test_refuses_to_predict_without_enough_weeks():
    result = forecast([5, 6, 7], 4)
    assert result["status"] == "insufficient_data"
    assert "predicted_demand" not in result


def test_refuses_to_predict_from_mostly_empty_history():
    assert forecast([0] * 20 + [3], 4)["status"] == "insufficient_data"


def test_stable_demand():
    result = forecast([10] * 30, 4)
    assert result["status"] == "ok"
    assert result["predicted_demand"] == 40
    assert result["confidence"] == "HIGH"


def test_seasonal_model_wins_on_seasonal_data():
    weekly = [100 if (i % 52) >= 40 else 10 for i in range(100)]
    result = forecast(weekly, 2)
    assert result["method"] == "seasonal naive"


def test_interval_brackets_estimate():
    result = forecast([8, 14, 9, 17, 6, 12, 15, 7, 11, 13, 9, 16], 3)
    assert result["lower"] <= result["predicted_demand"] <= result["upper"]


def test_detects_spike():
    hits = detect([10, 11, 9, 10, 12, 10, 11, 9, 95], "spike")
    assert [h[0] for h in hits] == [8]


def test_detects_drop_but_not_spike():
    values = [100, 104, 98, 101, 99, 103, 97, 20]
    assert [h[0] for h in detect(values, "drop")] == [7]
    assert detect(values, "spike") == []


def test_short_series_is_not_scored():
    assert detect([1, 1, 500], "both") == []


def test_constant_series_is_clean():
    assert detect([50] * 12, "both") == []


def test_endpoints_require_internal_key():
    assert client.post("/forecast", json={"weekly": [1], "horizon_weeks": 4}).status_code == 401
    assert client.post("/anomalies", json={"series": []}).status_code == 401


def test_anomaly_endpoint_returns_point_ids():
    points = [{"label": f"INV-{i}", "value": 100, "id": str(i)} for i in range(10)]
    points.append({"label": "INV-X", "value": 9000, "id": "x"})
    r = client.post("/anomalies", headers=KEY, json={"series": [{"id": "LARGE", "direction": "spike", "points": points}]})
    assert r.status_code == 200
    assert [x["point_id"] for x in r.json()["results"]] == ["x"]


def test_horizon_is_validated():
    assert client.post("/forecast", headers=KEY, json={"weekly": [1], "horizon_weeks": 0}).status_code == 422
