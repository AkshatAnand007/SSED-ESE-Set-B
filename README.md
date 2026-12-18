# Online Food Ordering System — Kubernetes Deployment & Monitoring (SSED ESE Set B)

## Student Details
- **Name:** Akshat Anand *(update if needed)*
- **University Roll Number:** `202401100400022`
- **Forked Repository:** https://github.com/AkshatAnand007/SSED-ESE-Set-B
- **Docker Hub Images:**
  - Backend: `akshatanand007/food-ordering-backend:v1` (https://hub.docker.com/r/akshatanand007/food-ordering-backend)
  - Frontend: `akshatanand007/food-ordering-frontend:v1` (https://hub.docker.com/r/akshatanand007/food-ordering-frontend)

---

## Application & Monitoring URLs (Docker Desktop Kubernetes)

| Service | Access URL | Details |
|---|---|---|
| **Food Ordering Frontend (Angular + Nginx)** | http://localhost:30080 | NodePort `30080` (also Ingress `k8s/07-ingress.yaml`) |
| **Backend Health Probe** | http://localhost:30080/api/health (in-cluster `http://backend.food-ordering.svc.cluster.local:8080/health`) | Used for Kubernetes `startupProbe`, `livenessProbe`, and `readinessProbe` |
| **Backend Prometheus Metrics** | http://localhost:30080/actuator/prometheus (in-cluster `http://backend.food-ordering.svc.cluster.local:8080/actuator/prometheus`) | Scraped by Prometheus |
| **Prometheus UI & Targets** | http://localhost:30090 | NodePort `30090` (`monitoring` namespace) |
| **Grafana Dashboard & Alerting** | http://localhost:30300 | NodePort `30300` (`admin` / `admin`) |

*(If using `kubectl port-forward` instead of NodePort: `kubectl port-forward -n food-ordering svc/frontend 8080:80`, `kubectl port-forward -n monitoring svc/prometheus 9090:9090`, `kubectl port-forward -n monitoring svc/grafana 3000:3000`.)*

---

## Q1: Containerization & Kubernetes Deployment

### 1. Multi-Stage Dockerfiles & Image Build/Push
- **Backend ([backend/Dockerfile](backend/Dockerfile)):**
  - Stage 1 (`maven:3.9-eclipse-temurin-17`): Resolves dependencies and builds Spring Boot JAR (`mvn clean package -DskipTests`).
  - Stage 2 (`eclipse-temurin:17-jre-alpine`): Runs as non-root user `spring` on port `8080`.
  - MySQL connection configured via environment variables (`DB_HOST`, `DB_PORT`, `DB_NAME`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SERVER_PORT`) in [application.properties](backend/src/main/resources/application.properties).
- **Frontend ([frontend/Dockerfile](frontend/Dockerfile)):**
  - Stage 1 (`node:20-alpine`): Installs npm packages and builds production Angular bundle (`npm run build -- --configuration production`).
  - Stage 2 (`nginx:alpine`): Serves static Angular files and reverse-proxies `/api/` and `/actuator/` to `http://backend:8080` via [frontend/nginx.conf](frontend/nginx.conf).

```powershell
# Build & tag
docker build -t akshatanand007/food-ordering-backend:v1 ./backend
docker build -t akshatanand007/food-ordering-frontend:v1 ./frontend

# Push to Docker Hub
docker login
docker push akshatanand007/food-ordering-backend:v1
docker push akshatanand007/food-ordering-frontend:v1
```

### 2. Kubernetes Manifests (`k8s/`)
- `k8s/00-namespace.yaml` — Namespace `food-ordering`
- `k8s/01-configmap.yaml` — `food-ordering-config` (`DB_HOST: mysql.food-ordering.svc.cluster.local`, `DB_PORT: 3306`, `DB_NAME: food`, `SERVER_PORT: 8080`)
- `k8s/02-secret.yaml` — `mysql-secret` (`MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`)
- `k8s/03-database-pvc.yaml` — `mysql-pvc` (`1Gi`, `ReadWriteOnce`, default cluster StorageClass `hostpath`)
- `k8s/04-database.yaml` — `mysql:8.0` Deployment (mounting `mysql-pvc` at `/var/lib/mysql`) + `ClusterIP` Service `mysql:3306`
- `k8s/05-backend.yaml` — `backend` Deployment (CPU/memory requests & limits, `startupProbe`/`livenessProbe`/`readinessProbe` on `/health`, ConfigMap + Secret env injection) + `ClusterIP` Service `backend:8080`
- `k8s/06-frontend.yaml` — `frontend` Deployment (CPU/memory requests & limits, HTTP probes on `/`) + `NodePort` Service `frontend:80 -> 30080`
- `k8s/07-ingress.yaml` — Standard `Ingress` routing `/api` → `backend:8080` and `/` → `frontend:80`

```powershell
kubectl apply -f k8s/
kubectl get pods,svc,pvc,ingress -n food-ordering
```

### 3. Q1 Verification Commands
```powershell
# Verify Pods, Services, and Bound PVC
kubectl get pods -n food-ordering
kubectl get svc -n food-ordering
kubectl get pvc -n food-ordering

# Verify Menu & Demo Order API (with MySQL persistence)
curl http://localhost:30080/api/menu
curl -X POST http://localhost:30080/api/orders -H "Content-Type: application/json" -d '{"items":[{"id":1,"name":"Margherita Pizza","price":249}]}'
curl http://localhost:30080/api/orders
```

---

## Q2: Performance Monitoring, Dashboarding & Alerting

### 1. Monitoring Stack Deployment (`k8s/monitoring/`)
Deployed into the `monitoring` namespace using standard Kubernetes manifests:
- `k8s/monitoring/00-namespace.yaml` — Namespace `monitoring`
- `k8s/monitoring/01-prometheus.yaml` — Prometheus (`prom/prometheus:v2.54.1`) scraping `backend.food-ordering.svc.cluster.local:8080/actuator/prometheus` and `kube-state-metrics.monitoring.svc.cluster.local:8080/metrics` (`NodePort 30090`)
- `k8s/monitoring/02-grafana.yaml` — Grafana (`grafana/grafana:11.2.2`, `NodePort 30300`) with auto-provisioned Prometheus datasource, dashboard, and alert rule
- `k8s/monitoring/03-kube-state-metrics.yaml` — `kube-state-metrics` (`v2.13.0`) + RBAC for backend Pod readiness metrics
- Standalone configs/exports:
  - Prometheus config: [prometheus/prometheus.yml](prometheus/prometheus.yml)
  - Grafana dashboard JSON: [grafana/food-ordering-dashboard.json](grafana/food-ordering-dashboard.json)
  - Grafana alert rule YAML: [grafana/alerting-rule.yaml](grafana/alerting-rule.yaml)

```powershell
kubectl apply -f k8s/monitoring/
kubectl get pods,svc -n monitoring
```

### 2. PromQL Queries & Interpretation
1. **HTTP Request Rate**
   ```promql
   sum(rate(http_server_requests_seconds_count[5m]))
   ```
   Calculates the total per-second HTTP request rate across all endpoints and status codes over a 5-minute sliding window.

2. **95th Percentile HTTP Response Latency**
   ```promql
   histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))
   ```
   Uses Micrometer histogram buckets (`management.metrics.distribution.percentiles-histogram.http.server.requests=true`) to estimate the latency threshold below which 95% of HTTP requests complete.

3. **HTTP 5xx Response Rate**
   ```promql
   sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
   ```
   Tracks the per-second rate of server-side 5xx errors across the Spring Boot API.

4. **Backend Pod Availability / Readiness (`kube-state-metrics`)**
   ```promql
   sum(kube_pod_status_ready{namespace="food-ordering", pod=~"backend-.*", condition="true"})
   ```
   Reports the number of Ready `backend` Pods in the `food-ordering` namespace.

### 3. Grafana Dashboard (`Food Ordering Application Performance`)
Auto-provisioned in Grafana (and exported at [grafana/food-ordering-dashboard.json](grafana/food-ordering-dashboard.json)) with 4 panels:
1. **HTTP Request Rate Over Time** (`timeseries`, req/s)
2. **95th Percentile HTTP Response Latency** (`timeseries`, seconds, threshold at `1s`)
3. **HTTP 5xx Response Rate** (`timeseries`, errors/s)
4. **Backend Pod Availability / Readiness** (`stat`, ready pod count)

### 4. Alert Rule & Zero-Traffic Protection
- **Rule Name:** `High p95 HTTP Response Latency (> 1s)`
- **Evaluation Interval / Pending Period:** Evaluated every `30s`, fires after `for: 2m`
- **Query with Minimum-Traffic Condition:**
  ```promql
  histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))
    and (sum(rate(http_server_requests_seconds_count[5m])) > 0.05)
  ```
- **False-Alert Prevention:** When there are no requests (or traffic is below `0.05 req/s`), `histogram_quantile` can yield `NaN` or stale spikes. The `and (... > 0.05)` filter suppresses the series during idle periods, and `noDataState: OK` ensures Grafana treats empty data as healthy (`OK`) rather than firing false alerts.
- **Controlled Demonstration:** Triggered slow requests via `/api/test/slow?ms=1600` (and 5xx via `/api/test/error`) to drive p95 latency above `1s` for > 2 minutes until the alert transitioned from `Pending` to `Firing`.

---

## Screenshots & Evidence

- **Kubernetes Pods, Services, Bound PVC & Ingress:** [00-kubectl-deployment-status.png](screenshots/00-kubectl-deployment-status.png)
- **Angular Frontend Menu & Demo Order Confirmation:** [01-frontend-menu-and-order.png](screenshots/01-frontend-menu-and-order.png)
- **Spring Boot `/actuator/prometheus` Metrics Endpoint:** [02-actuator-prometheus-metrics.png](screenshots/02-actuator-prometheus-metrics.png)
- **Prometheus Scrape Targets (`UP`):** [03-prometheus-targets-up.png](screenshots/03-prometheus-targets-up.png)
- **PromQL Query 1 (HTTP Request Rate):** [04-promql-query1-request-rate.png](screenshots/04-promql-query1-request-rate.png)
- **PromQL Query 2 (95th Percentile Latency):** [05-promql-query2-p95-latency.png](screenshots/05-promql-query2-p95-latency.png)
- **PromQL Query 3 (HTTP 5xx Response Rate):** [06-promql-query3-5xx-rate.png](screenshots/06-promql-query3-5xx-rate.png)
- **Grafana Dashboard (`Food Ordering Application Performance`):** [07-grafana-dashboard.png](screenshots/07-grafana-dashboard.png)
- **Grafana Latency Alert Rule (`Firing`):** [08-grafana-alert-firing.png](screenshots/08-grafana-alert-firing.png)
- **Raw Verification Outputs:** [evidence/verification-output.txt](evidence/verification-output.txt) and [evidence/alert-firing-output.txt](evidence/alert-firing-output.txt)
- **GitHub Fork Remote & Repo Structure:** [09-git-fork-and-repo.png](screenshots/09-git-fork-and-repo.png)
- **Docker Images & Registry Digests:** [10-docker-images-and-digests.png](screenshots/10-docker-images-and-digests.png)
- **K8s Probes, Limits, ConfigMap, Secret & DNS:** [11-k8s-probes-cm-secret.png](screenshots/11-k8s-probes-cm-secret.png)
- **MySQL PVC Persistence Across Pod Restart:** [12-api-and-mysql-persistence.png](screenshots/12-api-and-mysql-persistence.png)
- **Grafana Alert Rule Configuration:** [13-grafana-alert-rule-detail.png](screenshots/13-grafana-alert-rule-detail.png)
- **GitHub Pull Request #135:** [14-github-pr-135.png](screenshots/14-github-pr-135.png)
- **Full Formatted PDF Report:** [SSED_ESE_SetB_Akshat_Anand_202401100400022_Report.pdf](SSED_ESE_SetB_Akshat_Anand_202401100400022_Report.pdf)
