import os
import secrets
from typing import Literal

from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field

from .models import detect, forecast

app = FastAPI(title="Nexora AI forecasting service", version="1.0.0")


def require_key(x_internal_key: str = Header(default="")) -> None:
    expected = os.environ.get("AI_SERVICE_KEY", "dev-internal-key")
    if not secrets.compare_digest(x_internal_key.encode(), expected.encode()):
        raise HTTPException(status_code=401, detail="Invalid internal key")


class ForecastRequest(BaseModel):
    weekly: list[float] = Field(max_length=1000)
    horizon_weeks: int = Field(ge=1, le=26)


class Point(BaseModel):
    label: str
    value: float
    id: str | None = None


class Series(BaseModel):
    id: str
    direction: Literal["drop", "spike", "both"] = "both"
    points: list[Point] = Field(max_length=50_000)


class AnomalyRequest(BaseModel):
    series: list[Series] = Field(max_length=50)


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}


@app.post("/forecast", dependencies=[Depends(require_key)])
def forecast_endpoint(req: ForecastRequest) -> dict:
    return forecast(req.weekly, req.horizon_weeks)


@app.post("/anomalies", dependencies=[Depends(require_key)])
def anomalies_endpoint(req: AnomalyRequest) -> dict:
    results = []
    for s in req.series:
        for index, score, expected in detect([p.value for p in s.points], s.direction):
            p = s.points[index]
            results.append({"id": s.id, "label": p.label, "point_id": p.id,
                            "value": p.value, "score": score, "expected": expected})
    return {"results": results}
