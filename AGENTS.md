## Project

Psoriasis ebook landing page + dual-product checkout (BM RM39 base / EN $27 USD) with Stripe.

## Branch Workflow

- **Local dev**: `fix/local-dev-cors` branch (has CORS fix for 127.0.0.1)
- **Feature branches**: create from `master`
- **PR to master**: only feature commits — no local-dev/CORS commits

### Removing local-dev commits from a PR
If a branch accidentally includes local-dev commits (CORS fix, AGENTS.md, etc.):
1. `git checkout master && git pull`
2. `git checkout -b clean/<branch-name>` (fresh from master)
3. `git cherry-pick <sha>` each feature commit (skip local-dev commits)
4. Push clean branch, create new PR, close old one

## Java

- Project requires **Java 17** (Spring Boot 3.2.0)
- Default system Java is 1.8 — use full path to run:
  ```bash
  /Library/Java/JavaVirtualMachines/openjdk-17.jdk/Contents/Home/bin/java -jar target/psoriasis-backend-1.0.0.jar
  ```
- Build: `mvn clean package -DskipTests` (set JAVA_HOME to Java 17 first)

## Stripe

- **Test key** in `application.properties`: `stripe.secret-key`
- Test card: `4242 4242 4242 4242`, any future date, any CVC
- Price IDs (test mode):
  - BM: `price_1TkRRe9lkUEilcuQ8tzNzFuT`
  - EN: `price_1TkRSz9lkUEilcuQ8f12eX1X`

## Supabase (Database — free tier)

- Project: BebasPsoBackend
- URL: `https://ioerfxoqvulbopterdsn.supabase.co`
- Project ref: `ioerfxoqvulbopterdsn`
- Connection: `postgresql://postgres:[PASSWORD]@db.ioerfxoqvulbopterdsn.supabase.co:5432/postgres`
- Set env: `DATABASE_URL`, `DB_USERNAME=postgres`, `DB_PASSWORD`

## CHIP Collect (BM local payments)

- BM (RM 39 base + SST 8% + RM 1 processing fee = RM 43.12) → CHIP Collect (FPX / DuitNow / card)
- EN ($27 USD) → Stripe (credit card)
- Payment gateways are modular (`com.psoriasis.payment`): switch per product via `BM_PAYMENT_GATEWAY` (default `chip`) and `EN_PAYMENT_GATEWAY` (default `stripe`)
- API base: `https://gate.chip-in.asia/api/v1` (`chip.base-url`)
- Credentials/env:
  - `CHIP_SECRET_KEY` (`test_...` in test mode, `live_...` in production)
  - `CHIP_BRAND_ID` (from CHIP Portal → Developers → Brands)
  - `CHIP_CALLBACK_URL` (`https://yourdomain.com/api/payment/chip-callback`, HTTPS with no explicit port)
  - `CHIP_PUBLIC_KEY` (optional; fetched from `GET /public_key/` and cached when blank)
- BM amount is `4312` (RM 43.12 in cents): RM 39.00 base + SST 8% (RM 3.12) + RM 1.00 processing fee
- CHIP test card: `4444 3333 2222 1111` (non-3DS) / `5555 5555 5555 4444` (3DS), CVC `123`, any future expiry
- Callback verification: RSA-SHA256 `X-Signature` over the raw request body

## Production Checklist

### 1. Stripe (live mode)

| Property | Action |
|---|---|
| `stripe.secret-key` | Replace `sk_test_...` with `sk_live_...` |
| `stripe.webhook-secret` | Replace `whsec_test_...` with `whsec_live_...` |
| `stripe.price-bm` | Create BM price in Stripe live → update ID |
| `stripe.price-en` | Create EN price in Stripe live → update ID |

### 2. App URLs

| Property | Change to |
|---|---|
| `frontend.url` | `https://yourdomain.com` |
| `app.ebook.download-base-url` | `https://yourdomain.com/api/download` |
| CORS origins | frontend domain in SecurityConfig/nginx |

### 3. Secrets

| Property | Action |
|---|---|
| `app.jwt.secret` | Strong random secret (>= 256-bit) |
| `spring.datasource.password` | Production DB password |
| `spring.mail.username/password` | Real SMTP credentials |

### 4. Infrastructure

- Enable HTTPS (Fly.io / Cloudflare)
- Set up Stripe webhook endpoint → `https://yourdomain.com/api/webhooks/stripe`
- Set up ToyyibPay callback → `https://yourdomain.com/api/payment/toyyibpay-callback`
- Database: **Supabase (free tier)** — set `DATABASE_URL`, `DB_USERNAME`, `DB_PASSWORD` env vars
- Flyway will handle schema migrations on startup
- Redis is not required (disabled if not configured)

### 5. Deployment

All secrets go in `.env` (DO NOT COMMIT — listed in `.gitignore`).
Set them on Fly.io with:
```bash
fly secrets import < .env
```

Or deploy with env vars:
```bash
fly deploy --env STRIPE_SECRET_KEY=... --env DATABASE_URL=...
```

## Order Tracking

Gateways store orders in the `payment_orders` table via `PaymentOrder` model:
- **CHIP**: Stores purchase on creation, fetches full transaction details (ref no, payment channel, amount, fee, net, payment date) via `GET /purchases/{id}/` on callback/status check
- **Stripe**: Stores session on creation, webhook (`/api/webhooks/stripe`) captures payment intent, balance transaction (fee, net), refund date, and decline reason on `charge.refunded` / `payment_intent.payment_failed` events

Stripe webhook secret is still placeholder — set up real webhook endpoint in Stripe Dashboard pointing to `https://yourdomain.com/api/webhooks/stripe`.

## Frontend i18n

- `checkout` keys are at **root level** in both `en.json` and `ms.json` (not nested under `ebook`)
- If translation keys show as raw text, verify the key path matches the JSON structure
