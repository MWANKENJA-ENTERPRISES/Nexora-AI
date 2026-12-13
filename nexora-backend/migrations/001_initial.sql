-- NEXORA AI (NEXORA AI PRESS) PostgreSQL Schema Migration 001

CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    firebase_uid VARCHAR(128) UNIQUE NOT NULL,
    email VARCHAR(254) UNIQUE NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    role VARCHAR(24) NOT NULL DEFAULT 'user' CHECK (role IN ('user', 'owner', 'admin')),
    credits_balance INTEGER NOT NULL DEFAULT 25 CHECK (credits_balance >= 0),
    preferred_language VARCHAR(8) NOT NULL DEFAULT 'en' CHECK (preferred_language IN ('en', 'sw')),
    account_status VARCHAR(24) NOT NULL DEFAULT 'active' CHECK (account_status IN ('active', 'suspended')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ai_models (
    model_key VARCHAR(80) PRIMARY KEY,
    repo_id VARCHAR(200) NOT NULL,
    category VARCHAR(24) NOT NULL CHECK (category IN ('video', 'image', 'audio')),
    license_name VARCHAR(100) NOT NULL,
    min_vram_gb INTEGER NOT NULL,
    supports_quantization BOOLEAN NOT NULL DEFAULT TRUE,
    credit_multiplier NUMERIC(5,2) NOT NULL DEFAULT 1.0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS generation_jobs (
    job_id VARCHAR(64) PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    media_type VARCHAR(16) NOT NULL CHECK (media_type IN ('image', 'video', 'audio')),
    model_key VARCHAR(80) NOT NULL,
    prompt TEXT NOT NULL,
    negative_prompt TEXT,
    aspect_ratio VARCHAR(16) NOT NULL,
    resolution VARCHAR(16) NOT NULL,
    native_resolution BOOLEAN NOT NULL DEFAULT TRUE,
    duration_seconds INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(24) NOT NULL DEFAULT 'queued',
    credits_charged INTEGER NOT NULL DEFAULT 0,
    refunded BOOLEAN NOT NULL DEFAULT FALSE,
    output_path TEXT,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS credit_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    tx_type VARCHAR(24) NOT NULL CHECK (tx_type IN ('DEBIT', 'REFUND', 'PURCHASE', 'ADMIN_GRANT', 'ADMIN_DEDUCT')),
    credits_delta INTEGER NOT NULL,
    amount_tzs BIGINT NOT NULL DEFAULT 0,
    payment_method VARCHAR(32) NOT NULL DEFAULT 'NONE',
    payment_reference VARCHAR(128),
    phone_number VARCHAR(32),
    status VARCHAR(32) NOT NULL DEFAULT 'pending_verification',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_jobs_user_created ON generation_jobs(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_tx_user_created ON credit_transactions(user_id, created_at DESC);
