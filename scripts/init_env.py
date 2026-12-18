"""Create a local .env once without printing generated secrets."""
from pathlib import Path
from secrets import token_hex

root = Path(__file__).resolve().parents[1]
lines = (root / ".env.example").read_text(encoding="utf-8").splitlines()
keys = {"JWT_SECRET", "POSTGRES_PASSWORD", "GRAFANA_ADMIN_PASSWORD"}
for i, line in enumerate(lines):
    key = line.partition("=")[0]
    if key in keys:
        lines[i] = f"{key}={token_hex(32)}"
try:
    with (root / ".env").open("x", encoding="utf-8") as out:
        out.write("\n".join(lines) + "\n")
except FileExistsError:
    raise SystemExit("Existing .env left unchanged. Check its settings against .env.example.")
print("Created .env. Set SPRING_PROFILES_ACTIVE=demo only for an isolated local demo.")
