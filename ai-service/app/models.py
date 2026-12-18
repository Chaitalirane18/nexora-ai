"""Forecasting and anomaly detection. Pure Python: small inputs, no heavy numeric dependencies."""
from math import sqrt
from statistics import median

MIN_WEEKS = 8
MIN_SALE_WEEKS = 4
SEASON = 52


def _predict(history: list[float], method: str) -> float:
    """One-week-ahead prediction using the given method."""
    if method == "seasonal_naive":
        return history[-SEASON]
    if method == "moving_average":
        window = history[-8:]
        return sum(window) / len(window)
    level = history[0]  # exponential smoothing
    for value in history[1:]:
        level = 0.3 * value + 0.7 * level
    return level


def forecast(weekly: list[float], horizon: int) -> dict:
    sale_weeks = sum(1 for v in weekly if v > 0)
    if len(weekly) < MIN_WEEKS or sale_weeks < MIN_SALE_WEEKS:
        return {
            "status": "insufficient_data",
            "weeks_available": len(weekly),
            "explanation": f"A forecast needs at least {MIN_WEEKS} complete weeks of history with sales in "
                           f"{MIN_SALE_WEEKS} or more of them. This product has {len(weekly)} week(s), "
                           f"{sale_weeks} with sales, so no prediction was made.",
        }
    candidates = ["moving_average", "exponential_smoothing"]
    if len(weekly) >= SEASON + MIN_WEEKS:
        candidates.append("seasonal_naive")
    holdout = min(8, len(weekly) // 3)
    errors = {}
    for method in candidates:
        residuals = [weekly[i] - _predict(weekly[:i], method) for i in range(len(weekly) - holdout, len(weekly))]
        errors[method] = sum(abs(r) for r in residuals) / holdout
    best = min(errors, key=errors.get)
    if best == "seasonal_naive":
        start = len(weekly) - SEASON
        demand = sum(weekly[start + (h % SEASON)] for h in range(horizon))
    else:
        demand = _predict(weekly, best) * horizon
    mae = errors[best]
    mean = sum(weekly) / len(weekly)
    relative = mae / mean if mean else float("inf")
    confidence = "HIGH" if relative < 0.25 and len(weekly) >= 26 else "MEDIUM" if relative < 0.6 else "LOW"
    spread = 1.25 * mae * sqrt(horizon)
    name = best.replace("_", " ")
    return {
        "status": "ok",
        "predicted_demand": round(demand, 1),
        "lower": round(max(0.0, demand - spread), 1),
        "upper": round(demand + spread, 1),
        "method": name,
        "confidence": confidence,
        "weeks_used": len(weekly),
        "backtest_mae": round(mae, 2),
        "explanation": f"Estimate from {len(weekly)} weeks of sales using {name}, the model with the lowest error when "
                       f"back-tested on the last {holdout} weeks (mean absolute error {mae:.1f} units/week). "
                       "This is a statistical estimate, not a guarantee.",
    }


def detect(values: list[float], direction: str, threshold: float = 3.5) -> list[tuple[int, float, float]]:
    """Robust z-score outliers (median / MAD). Returns (index, score, expected)."""
    if len(values) < 8:
        return []
    centre = median(values)
    mad = median(abs(v - centre) for v in values)
    # Floor the scale so a near-constant series does not flag trivial wobble.
    scale = max(1.4826 * mad, 0.05 * abs(centre), 1e-9)
    found = []
    for i, v in enumerate(values):
        z = (v - centre) / scale
        hit = z <= -threshold if direction == "drop" else z >= threshold if direction == "spike" else abs(z) >= threshold
        if hit:
            found.append((i, round(abs(z), 2), centre))
    return found
