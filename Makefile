# Shortcuts for common tasks. Run `make help` to list them.
.DEFAULT_GOAL := help
COMPOSE := docker compose

.PHONY: help up down clean logs ps psql topics test-detector load-test

help: ## List targets
	@grep -E '^[a-zA-Z_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  %-16s %s\n", $$1, $$2}'

up: ## Build and start the whole stack
	$(COMPOSE) up -d --build

down: ## Stop the stack (keeps data volumes)
	$(COMPOSE) down

clean: ## Stop the stack and DELETE all data volumes
	$(COMPOSE) down -v

logs: ## Follow logs of all services
	$(COMPOSE) logs -f --tail=100

ps: ## Show service status and health
	$(COMPOSE) ps

psql: ## Open a psql shell in the database
	$(COMPOSE) exec postgres sh -c 'psql -U "$$POSTGRES_USER" -d "$$POSTGRES_DB"'

topics: ## List Kafka topics
	$(COMPOSE) exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --describe

test-detector: ## Run detector unit + integration tests (needs Docker)
	cd fraud-detector && mvn -B verify

load-test: ## 1,000 TPS end-to-end latency test (stack must be running)
	cd load-test && pip install -q -r requirements.txt && python run_load_test.py --tps 1000 --duration 120
