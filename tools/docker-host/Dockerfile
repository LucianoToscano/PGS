# Host-only development image. Supply an independently verified digest for a frozen base.
ARG BASE_IMAGE=python:3.12-slim-bookworm
FROM ${BASE_IMAGE}
RUN apt-get update && apt-get install -y --no-install-recommends g++ ca-certificates && rm -rf /var/lib/apt/lists/*
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 HOME=/tmp
WORKDIR /workspace
USER 10001:10001
ENTRYPOINT ["python", "-B", "pgs/native_host_harness.py"]
CMD ["--list"]
