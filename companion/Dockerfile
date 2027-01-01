FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt && mkdir /data && chown 10001 /data
COPY main.py .
ENV PUFF_DB=/data/puffdeck.sqlite
USER 10001
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8098", "--workers", "1", "--no-access-log"]
