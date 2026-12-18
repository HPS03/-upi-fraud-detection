# Analyst API

Use `http://localhost:8080` for Spring Boot or the same paths through the dashboard at `http://localhost:3000`. The examples use a local demo database. Keep the access token in your current shell session.

## Read the alert queue in PowerShell

```powershell
$base = 'http://localhost:8080'
$body = @{ username = 'analyst'; password = 'analyst123' } | ConvertTo-Json
$session = Invoke-RestMethod -Method Post -Uri "$base/api/auth/login" -ContentType 'application/json' -Body $body
$headers = @{ Authorization = "Bearer $($session.token)" }
$page = Invoke-RestMethod -Uri "$base/api/alerts?status=OPEN&size=10" -Headers $headers
$page.content | Format-Table id, txnId, riskLevel, riskScore, status
```

The login response includes `token`, `expiresAt` and `user`. Send the token as `Authorization: Bearer <token>` on subsequent API requests. If the queue is empty, check that the simulator is running and wait for the next flagged payment.

## Endpoints

Analysts and administrators can access all rows below except the last two, which require the administrator role.

| Method | Path | What it does |
| --- | --- | --- |
| GET | `/api/auth/me` | Returns the signed-in user |
| GET | `/api/alerts` | Filters by riskLevel, status, rule, from, to or vpa. Pages start at 0 and size ranges from 1 to 200 |
| GET | `/api/alerts/{id}` | Returns the payment, triggered rules, model explanation and review history |
| POST | `/api/alerts/{id}/action` | Records a decision and optional note |
| GET | `/api/stats/overview` | Summarizes the last 60 minutes by default |
| GET | `/api/vpa/{vpa}/history` | Returns the address's payment history, with a default limit of 50 |
| GET | `/api/vpa/{vpa}/network` | Shows linked addresses over the last 1,440 minutes by default |
| GET | `/api/evaluation` | Compares alerts with simulator labels. Omit windowMinutes for all data |
| GET | `/api/admin/rules` | Reads the current rule configuration |
| PUT | `/api/admin/rules` | Updates the rules supplied in the request body |

URL-encode the virtual payment address (VPA) in paths. For a review decision, send one of `MARK_FRAUD`, `MARK_SAFE` or `ESCALATE` with a note of up to 1,000 characters. This example changes an alert's status if submitted.

```json
{
  "action": "ESCALATE",
  "note": "Check the new device against the payer's previous activity."
}
```

## Live events and service checks

Connect a STOMP client to `ws://localhost:3000/ws`. Put the bearer token in the STOMP CONNECT frame's Authorization header. Subscribe to `/topic/alerts` for new alerts and `/topic/alert-updates` for review decisions.

| Local URL | Expected response |
| --- | --- |
| [Detector readiness](http://localhost:8080/actuator/health/readiness) | Status UP after startup |
| [ML health](http://localhost:8000/health) | model_loaded is true when ready to score |
| [Model details](http://localhost:8000/model) | Training metadata and score percentiles |
| [FastAPI docs](http://localhost:8000/docs) | Interactive schemas for single and batch scoring |

See the [controllers](../fraud-detector/src/main/java/com/upifraud/detector/api/) and [request and response types](../fraud-detector/src/main/java/com/upifraud/detector/dto/Dtos.java) for the full contract.
