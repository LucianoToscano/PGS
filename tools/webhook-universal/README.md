# PGS Webhook Universal — offline contract prototype

Related to the existing source gateway; this is a draft, not a second deployed gateway. Uses only synthetic fixtures and no network, credentials, external endpoints, or production changes.

Run: `node tools/webhook-universal/test.mjs`. The assertions cover documented RocketMap Pokémon and raid event shapes, nullable IV, timestamps, expiry, coordinates, duplicate observations, unsupported events and disabled source policy. The prototype does not infer exact coordinates from verified TTH, does not publish Hundo data, and does not process account or location telemetry.

The caller-provided source policy is **not** authentication. Before any production work: reconcile the existing gateway and feed adapters; review source licenses and authorization; implement HMAC/signature verification over raw bytes, replay protection, durable idempotency, quotas and rate limiting, retries, observability, retention, opt-in destination delivery, and isolated staging; validate per-source data provenance. No source is enabled by this draft. Other event categories and integrations remain unimplemented. Do not change the existing Hundo Worker or its cadence.

Reference contracts: [RocketMap webhooks](https://rocketmap.readthedocs.io/en/develop/extras/webhooks.html), [CloudEvents](https://cloudevents.io/), [Standard Webhooks](https://www.standardwebhooks.com/), [PokeAlarm](https://pa.readthedocs.io/en/latest/).
