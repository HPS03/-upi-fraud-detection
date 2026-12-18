"""ML scoring service (FastAPI).

POST /score         one feature vector  -> anomaly score + top features
POST /score/batch   many feature vectors -> one result each (the detector uses this)
GET  /health        liveness + whether the model is loaded
GET  /model         model metadata (training stats, score percentiles)
GET  /metrics       Prometheus metrics

Endpoints are plain `def`, not `async def`: scikit-learn is CPU-bound and
blocking, so FastAPI runs them in its thread pool instead of blocking the
event loop.
"""
from __future__ import annotations

import logging
import os
import time
from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException, Response
from prometheus_client import CONTENT_TYPE_LATEST, Counter, Histogram, generate_latest
from pydantic import BaseModel, Field

from .model import AnomalyModel

log = logging.getLogger("ml-service")
MODEL_DIR = os.getenv("MODEL_DIR", "models")

REQUESTS = Counter("ml_score_requests_total", "Scoring requests", ["endpoint"])
SCORED = Counter("ml_transactions_scored_total", "Transactions scored")
LATENCY = Histogram("ml_score_latency_seconds", "Scoring latency", ["endpoint"],
                    buckets=(0.001, 0.0025, 0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1))

_model: AnomalyModel | None = None


def load_model() -> None:
    global _model
    if _model is not None:      # already set (e.g. injected by tests)
        return
    try:
        _model = AnomalyModel.load(MODEL_DIR)
        log.warning("loaded model %s from %s", _model.version, MODEL_DIR)
    except FileNotFoundError:
        # Start anyway: /health reports model_loaded=false, /score returns 503,
        # and the detector's circuit breaker falls back to rules only.
        log.error("no model found in %s; run `python -m training.train --out %s`", MODEL_DIR, MODEL_DIR)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    load_model()
    yield


app = FastAPI(title="ml-service", version="1.0.0", lifespan=lifespan)


def set_model(model: AnomalyModel | None) -> None:
    """For tests."""
    global _model
    _model = model


class Features(BaseModel):
    txn_id: str | None = Field(default=None, max_length=64)
    amount_zscore: float = Field(ge=-1000, le=1000)
    hour_of_day: int = Field(ge=0, le=23)
    txn_count_10m: int = Field(ge=0)
    is_new_device: int = Field(ge=0, le=1)
    distance_from_last_km: float = Field(ge=0)
    payee_fanin_10m: int = Field(ge=0)


class TopFeature(BaseModel):
    feature: str
    value: float
    contribution: float


class ScoreResponse(BaseModel):
    txn_id: str | None = None
    anomaly_score: float
    top_features: list[TopFeature]
    model_version: str | None = None


class BatchRequest(BaseModel):
    items: list[Features] = Field(max_length=2000)


class BatchResponse(BaseModel):
    results: list[ScoreResponse]
    model_version: str


def _require_model() -> AnomalyModel:
    if _model is None:
        raise HTTPException(status_code=503, detail="model not loaded")
    return _model


@app.get("/health")
def health() -> dict:
    return {"status": "UP", "model_loaded": _model is not None,
            "model_version": _model.version if _model else None}


@app.get("/model")
def model_info() -> dict:
    return _require_model().metadata


@app.post("/score", response_model=ScoreResponse)
def score(features: Features) -> ScoreResponse:
    model = _require_model()
    REQUESTS.labels("score").inc()
    t0 = time.perf_counter()
    r = model.score([features.model_dump()])[0]
    LATENCY.labels("score").observe(time.perf_counter() - t0)
    SCORED.inc()
    return ScoreResponse(txn_id=features.txn_id, anomaly_score=r.anomaly_score,
                         top_features=r.top_features, model_version=model.version)


@app.post("/score/batch", response_model=BatchResponse)
def score_batch(req: BatchRequest) -> BatchResponse:
    model = _require_model()
    REQUESTS.labels("batch").inc()
    t0 = time.perf_counter()
    results = model.score([f.model_dump() for f in req.items])
    LATENCY.labels("batch").observe(time.perf_counter() - t0)
    SCORED.inc(len(results))
    return BatchResponse(
        results=[ScoreResponse(txn_id=f.txn_id, anomaly_score=r.anomaly_score, top_features=r.top_features)
                 for f, r in zip(req.items, results)],
        model_version=model.version)


@app.get("/metrics")
def metrics() -> Response:
    return Response(generate_latest(), media_type=CONTENT_TYPE_LATEST)
