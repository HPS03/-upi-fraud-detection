# Build context is the REPO ROOT (see docker-compose.yml), because training
# imports the simulator to generate normal traffic.
FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PYTHONPATH=/app \
    MODEL_DIR=/app/models
WORKDIR /app

COPY ml-service/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY txn-simulator/simulator ./simulator
COPY ml-service/app ./app
COPY ml-service/training ./training

# Train at build time: deterministic (fixed seeds), takes about a minute, and
# avoids committing a binary pickle tied to one scikit-learn version.
RUN python -m training.train --out /app/models

RUN useradd --system --no-create-home app
USER app

EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
