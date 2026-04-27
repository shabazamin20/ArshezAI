# ArshezAI — AI HR Recruiter Agent

An end-to-end AI-powered recruiting platform built with Spring Boot 3 + Claude (Anthropic) + React. It sources candidates, scores them, sends personalised outreach emails, and schedules interviews via a browser-based voice interface — all backed by Google Calendar.

---

## Architecture

```
Recruiter fills job form
       ↓
SourcingAgent  (Claude Haiku + Tavily)        → finds candidates on the web
       ↓
GradingAgent   (Claude Haiku, prompt-cached)  → scores candidates 0-100
       ↓
Recruiter reviews & shortlists in dashboard
       ↓
OutreachService (Claude Haiku)                → personalised email + scheduling link
       ↓
Candidate opens link → VoiceInterview page (browser Web Speech API)
       ↓
VoiceConversationAgent (Claude Sonnet, agentic loop) → schedule_interview tool
       ↓
GoogleCalendarService                         → creates event + Google Meet link
       ↓
Dashboard updated; calendar invite sent to both parties
```

---

## Prerequisites

| Tool | Version | Notes |
|------|---------|-------|
| Java | 21+ | `java -version` |
| Maven | 3.9+ | `mvn -version` (or use `./mvnw`) |
| MySQL | 8.0+ | Running locally on port 3306 |
| Node.js | 20+ | Only needed for local frontend dev |

API keys needed: **Anthropic**, **Tavily**, **Google OAuth2** (Calendar).

---

## Local MySQL Setup

```bash
# Log into MySQL as root
mysql -u root -p

# Create the database (Flyway creates all tables automatically)
CREATE DATABASE hragent
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

# Create a dedicated user (optional but recommended)
CREATE USER 'hragent'@'localhost' IDENTIFIED BY 'changeme';
GRANT ALL PRIVILEGES ON hragent.* TO 'hragent'@'localhost';
FLUSH PRIVILEGES;
EXIT;
```

---

## Running Locally

### 1. Configure environment variables

```bash
# Copy the example env file
cp .env.example .env

# Fill in your values:
#   DEV_DB_USERNAME, DEV_DB_PASSWORD
#   ANTHROPIC_API_KEY
#   TAVILY_API_KEY  (get from tavily.com)
#   GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, GOOGLE_REFRESH_TOKEN
#   SMTP_USERNAME, SMTP_PASSWORD
```

Then export them into your shell before running Maven:

```bash
# bash / zsh
export $(grep -v '^#' .env | xargs)
```

Or configure them in your IDE's run configuration (IntelliJ: Run → Edit Configurations → Environment Variables).

### 2. Start the backend

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

On first run, Flyway will automatically apply `V1__init_schema.sql` and create all tables.

### 3. Verify it's running

```bash
curl http://localhost:8080/api/health
```

Expected response:
```json
{
  "status": "UP",
  "app": "ArshezAI HR Agent",
  "timestamp": "2025-...",
  "db": "UP",
  "schema_version": "0.1.0"
}
```

```bash
curl http://localhost:8080/actuator/health
```

### 4. Start the frontend (dev mode)

```bash
cd frontend
npm install
npm run dev
# Opens http://localhost:5173
# API calls proxy to http://localhost:8080 via vite.config.ts
```

### 5. Build a deployable JAR

```bash
mvn package -DskipTests
# Produces: target/hr-agent-1.0.0.jar  (includes compiled frontend)

# Test it locally:
java -jar target/hr-agent-1.0.0.jar --spring.profiles.active=dev
```

---

## Deploying to Railway

### Step 1: Push to GitHub

```bash
cd hr-agent
git init
git add .
git commit -m "feat: initial ArshezAI HR agent"
git remote add origin https://github.com/YOUR_USERNAME/arshez-ai.git
git push -u origin main
```

### Step 2: Create a Railway project

1. Go to [railway.app](https://railway.app) → **New Project**
2. Select **Deploy from GitHub repo** → choose your repository
3. Railway detects the `Dockerfile` automatically and starts building

### Step 3: Add a MySQL service

1. In your Railway project → **+ New** → **Database** → **MySQL**
2. Railway provisions MySQL and auto-injects these variables into your service:
   - `MYSQLHOST`, `MYSQLPORT`, `MYSQLDATABASE`, `MYSQLUSER`, `MYSQLPASSWORD`
3. No manual DB config needed — ArshezAI reads these env vars directly

### Step 4: Set environment variables

In Railway → your service → **Variables** tab, add:

```
SPRING_PROFILE=prod

# Anthropic
ANTHROPIC_API_KEY=sk-ant-...

# Tavily
TAVILY_API_KEY=tvly-...

# Google Calendar
GOOGLE_CLIENT_ID=...
GOOGLE_CLIENT_SECRET=...
GOOGLE_REFRESH_TOKEN=...
GOOGLE_CALENDAR_ID=primary
GOOGLE_RECRUITER_EMAIL=recruiter@yourcompany.com

# Gmail SMTP
SMTP_USERNAME=you@gmail.com
SMTP_PASSWORD=xxxx xxxx xxxx xxxx   # Gmail App Password (not account password)

# App URL — update after Railway assigns your domain
APP_BASE_URL=https://YOUR-APP.railway.app
```

> **MYSQLHOST / MYSQLPORT / MYSQLDATABASE / MYSQLUSER / MYSQLPASSWORD** are injected automatically by the Railway MySQL service — do not add these manually.

### Step 5: Verify deployment

Once the build finishes and the container is healthy:

```bash
# Replace with your Railway domain
curl https://YOUR-APP.railway.app/api/health
```

Expected:
```json
{
  "status": "UP",
  "app": "ArshezAI HR Agent",
  "db": "UP",
  "schema_version": "0.1.0"
}
```

```bash
curl https://YOUR-APP.railway.app/actuator/health
```

Railway also uses `/actuator/health` as the container health check — the service shows **Healthy** in the dashboard when this returns `{"status":"UP"}`.

### Step 6: Monitor logs

```bash
# Install Railway CLI
npm install -g @railway/cli
railway login

# Tail production logs
railway logs --tail
```

---

## Google Calendar Setup (one-time)

ArshezAI needs OAuth2 credentials to create calendar events on the recruiter's behalf.

### 1. Create a Google Cloud project

1. [console.cloud.google.com](https://console.cloud.google.com) → New Project: `ArshezAI`
2. **APIs & Services** → **Enable APIs** → search `Google Calendar API` → Enable

### 2. Create OAuth 2.0 credentials

1. **APIs & Services** → **Credentials** → **Create Credentials** → **OAuth 2.0 Client ID**
2. Application type: **Desktop app** — Name: `ArshezAI`
3. Download `credentials.json`

### 3. Get a refresh token (run once)

```bash
pip install google-auth-oauthlib
```

```python
# get_refresh_token.py
from google_auth_oauthlib.flow import InstalledAppFlow

flow = InstalledAppFlow.from_client_secrets_file(
    'credentials.json',
    scopes=['https://www.googleapis.com/auth/calendar']
)
creds = flow.run_local_server(port=0)
print("Refresh Token:", creds.refresh_token)
```

```bash
python get_refresh_token.py
```

Copy the printed refresh token into your `.env` as `GOOGLE_REFRESH_TOKEN`.

---

## API Reference

| Method | Path | Description |
|--------|------|-------------|
| `GET`  | `/api/health` | App + DB health check |
| `POST` | `/api/jobs` | Create job requisition |
| `GET`  | `/api/jobs` | List all jobs |
| `POST` | `/api/jobs/{id}/source` | Trigger candidate sourcing (async) |
| `GET`  | `/api/jobs/{id}/candidates` | List candidates for a job |
| `PUT`  | `/api/candidates/{id}/status` | Shortlist or reject a candidate |
| `POST` | `/api/candidates/{id}/outreach` | Send outreach email |
| `GET`  | `/api/interviews/token/{token}` | Get interview by scheduling token (public) |
| `POST` | `/api/voice/chat` | Process one voice conversation turn |
| `GET`  | `/api/dashboard/stats` | Dashboard counts |
| `GET`  | `/swagger-ui.html` | Interactive API docs |
| `GET`  | `/actuator/health` | Spring Actuator health (used by Railway) |

---

## Project Structure

```
hr-agent/
├── pom.xml                              # Maven deps + frontend-maven-plugin
├── Dockerfile                           # Multi-stage: Maven build → JRE runtime
├── .env.example                         # Copy to .env, fill in secrets
├── .gitignore
├── src/main/java/com/hragent/
│   ├── HrAgentApplication.java          # Main class (@EnableAsync)
│   ├── config/
│   │   ├── SecurityConfig.java          # Permit-all + CORS
│   │   ├── ClaudeConfig.java            # AnthropicClient bean
│   │   ├── CorsConfig.java              # Legacy CORS filter (kept for compat)
│   │   └── AppConfig.java               # ObjectMapper, async executor
│   ├── model/                           # JPA entities
│   ├── repository/                      # Spring Data repos
│   ├── dto/                             # Request/response shapes
│   ├── service/                         # Business logic
│   ├── agent/                           # Claude agents
│   │   ├── SourcingAgent.java           # Tavily + Claude sourcing
│   │   ├── GradingAgent.java            # Prompt-cached batch grading
│   │   └── VoiceConversationAgent.java  # Agentic scheduling loop
│   ├── controller/
│   │   ├── HealthController.java        # /api/health
│   │   └── ...                          # Job, Candidate, Interview, Voice, Dashboard
│   ├── exception/                       # GlobalExceptionHandler
│   └── util/PromptBuilder.java          # All Claude prompts in one place
├── src/main/resources/
│   ├── application.properties           # Base config (Railway env vars)
│   ├── application-dev.properties       # Local dev overrides
│   ├── application-prod.properties      # Production-only secrets
│   └── db/migration/V1__init_schema.sql # Flyway: creates all tables
└── frontend/                            # React 18 + Vite 5 + Tailwind CSS
    ├── src/
    │   ├── pages/                       # Dashboard, VoiceInterview, etc.
    │   ├── api/client.ts                # Axios API wrappers
    │   └── types/index.ts               # TypeScript interfaces
    └── vite.config.ts                   # Outputs to src/main/resources/static/
```
