FROM python:3.12-slim
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PORT=8000 PORT_HEALTH=8000
WORKDIR /app
COPY requirements-cloud.txt .
RUN pip install --no-cache-dir -r requirements-cloud.txt && useradd --system --uid 10001 moa
COPY cloud.py store.py postgres_store.py place_search.py identify.py visits.py ./
USER moa
EXPOSE 8000
CMD ["sh","-c","exec gunicorn --no-control-socket --workers 1 --threads 4 --timeout 60 --bind 0.0.0.0:${PORT:-8000} cloud:app"]
