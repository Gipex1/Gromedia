-- ============================================================
-- V1__init.sql
-- Схема БД Gromedia (PostgreSQL + Flyway)
-- ============================================================

-- 1. Пользователи (JWT-аутентификация)
CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(100) NOT NULL UNIQUE,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(30)  NOT NULL DEFAULT 'ROLE_USER',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 2. Готовые видео (метаданные; сами файлы на диске)
CREATE TABLE videos (
    id            BIGSERIAL PRIMARY KEY,
    title         VARCHAR(255) NOT NULL,
    filename      VARCHAR(255) NOT NULL UNIQUE,      -- UUID-имя на диске
    original_name VARCHAR(255) NOT NULL,
    mime_type     VARCHAR(100) NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    owner_id      BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 3. Задачи чанковой загрузки
CREATE TABLE upload_tasks (
    id             VARCHAR(36) PRIMARY KEY,          -- UUID сессии загрузки
    original_name  VARCHAR(255) NOT NULL,
    mime_type      VARCHAR(100) NOT NULL,
    total_size     BIGINT       NOT NULL,
    chunk_size     BIGINT       NOT NULL,
    total_chunks   INT          NOT NULL,
    uploaded_count INT          NOT NULL DEFAULT 0,
    status         VARCHAR(20)  NOT NULL DEFAULT 'uploading',
    owner_id       BIGINT       REFERENCES users(id) ON DELETE SET NULL,
    video_id       BIGINT       REFERENCES videos(id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_upload_status CHECK (status IN ('uploading','completed','failed'))
);

-- Индексы под частые запросы
CREATE INDEX idx_videos_created_at   ON videos(created_at DESC);
CREATE INDEX idx_videos_owner        ON videos(owner_id);
CREATE INDEX idx_upload_tasks_owner  ON upload_tasks(owner_id);
CREATE INDEX idx_upload_tasks_status ON upload_tasks(status);