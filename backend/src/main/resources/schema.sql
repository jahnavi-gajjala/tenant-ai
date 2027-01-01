CREATE EXTENSION IF NOT EXISTS vector;
CREATE TABLE IF NOT EXISTS tenants (
 id UUID PRIMARY KEY, name VARCHAR(160) NOT NULL, email VARCHAR(255) NOT NULL,
 api_key_hash CHAR(64) NOT NULL UNIQUE, plan VARCHAR(20) NOT NULL DEFAULT 'FREE' CHECK (plan IN ('FREE','PRO')), active BOOLEAN NOT NULL DEFAULT TRUE,
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS plan VARCHAR(20) NOT NULL DEFAULT 'FREE';

CREATE TABLE IF NOT EXISTS documents (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
 filename VARCHAR(255) NOT NULL, content_type VARCHAR(120), created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_documents_tenant ON documents(tenant_id);
CREATE TABLE IF NOT EXISTS document_chunks (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
 document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
 chunk_index INT NOT NULL, content TEXT NOT NULL, embedding VECTOR(1536) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_chunks_tenant ON document_chunks(tenant_id);
-- No ANN index on purpose. An IVFFlat index created on an empty table (lists=100, probes=1) silently
-- returns too few or no rows, so answerable questions came back as "I don't know". Exact search over one
-- tenant's chunks (idx_chunks_tenant) is fast at this scale and always finds the true nearest chunks.
DROP INDEX IF EXISTS idx_chunks_embedding;
CREATE TABLE IF NOT EXISTS chat_messages (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
 question TEXT NOT NULL, answer TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_chat_tenant_created ON chat_messages(tenant_id, created_at DESC);


CREATE TABLE IF NOT EXISTS tenant_users (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
 email VARCHAR(255) NOT NULL, password_hash VARCHAR(100) NOT NULL,
 role VARCHAR(30) NOT NULL DEFAULT 'OWNER', created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
 UNIQUE (tenant_id, email)
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_tenant_users_email ON tenant_users(LOWER(email));
CREATE TABLE IF NOT EXISTS dashboard_sessions (
 id UUID PRIMARY KEY, user_id UUID NOT NULL REFERENCES tenant_users(id) ON DELETE CASCADE,
 token_hash CHAR(64) NOT NULL UNIQUE, expires_at TIMESTAMPTZ NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_dashboard_sessions_expiry ON dashboard_sessions(expires_at);


-- One usage bucket per tenant and calendar month. The unique key makes quota
-- reservations atomic even when several chat requests arrive concurrently.
CREATE TABLE IF NOT EXISTS tenant_monthly_usage (
 tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
 period_start DATE NOT NULL,
 questions_used INTEGER NOT NULL DEFAULT 0 CHECK (questions_used >= 0),
 PRIMARY KEY (tenant_id, period_start)
);


-- Fixed-window chat request counters. The primary key serializes concurrent requests
-- for the same tenant/minute, including requests served by different app instances.
CREATE TABLE IF NOT EXISTS tenant_rate_limits (
 tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
 window_start TIMESTAMPTZ NOT NULL,
 request_count INTEGER NOT NULL DEFAULT 0 CHECK (request_count >= 0),
 PRIMARY KEY (tenant_id, window_start)
);
CREATE INDEX IF NOT EXISTS idx_tenant_rate_limits_window ON tenant_rate_limits(window_start);


-- Stripe billing metadata. Stripe is the source of truth for subscription state.
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS stripe_customer_id VARCHAR(255);
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS stripe_subscription_id VARCHAR(255);
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS subscription_status VARCHAR(40);
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS current_period_end TIMESTAMPTZ;
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
-- Prevent older, out-of-order Stripe subscription events from overwriting newer state.
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS last_subscription_event_created BIGINT NOT NULL DEFAULT 0;
CREATE UNIQUE INDEX IF NOT EXISTS idx_tenants_stripe_customer ON tenants(stripe_customer_id) WHERE stripe_customer_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_tenants_stripe_subscription ON tenants(stripe_subscription_id) WHERE stripe_subscription_id IS NOT NULL;
CREATE TABLE IF NOT EXISTS billing_events (
  event_id VARCHAR(255) PRIMARY KEY,
  event_type VARCHAR(120) NOT NULL,
  received_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
