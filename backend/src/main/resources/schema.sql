CREATE TABLE IF NOT EXISTS fc_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  follow_version BIGINT NOT NULL DEFAULT 0,
  phone VARCHAR(20) NOT NULL UNIQUE,
  nickname VARCHAR(50) NOT NULL,
  password_hash VARCHAR(100) NULL,
  avatar VARCHAR(512) NULL,
  role VARCHAR(20) NOT NULL,
  created_at TIMESTAMP NOT NULL
);
CREATE TABLE IF NOT EXISTS fc_event (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  organizer_id BIGINT NOT NULL,
  title VARCHAR(100) NOT NULL,
  category VARCHAR(20) NOT NULL,
  city VARCHAR(30) NOT NULL,
  venue VARCHAR(100) NOT NULL,
  address VARCHAR(200) NOT NULL,
  description VARCHAR(4000) NOT NULL,
  starts_at TIMESTAMP NOT NULL,
  ends_at TIMESTAMP NOT NULL,
  sale_starts_at TIMESTAMP NOT NULL,
  sale_ends_at TIMESTAMP NOT NULL,
  status VARCHAR(20) NOT NULL,
  poster VARCHAR(128),
  theme VARCHAR(20) NOT NULL,
  created_at TIMESTAMP NOT NULL,
  FOREIGN KEY (organizer_id) REFERENCES fc_user(id)
);
CREATE TABLE IF NOT EXISTS fc_ticket_type (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_id BIGINT NOT NULL,
  name VARCHAR(40) NOT NULL,
  price_cents INT NOT NULL,
  total_stock INT NOT NULL,
  available_stock INT NOT NULL,
  per_user_limit INT NOT NULL,
  sale_mode VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
  sale_starts_at DATETIME NULL,
  sale_ends_at DATETIME NULL,
  FOREIGN KEY (event_id) REFERENCES fc_event(id),
  CHECK (price_cents >= 0),
  CHECK (available_stock >= 0 AND available_stock <= total_stock)
);
CREATE TABLE IF NOT EXISTS fc_order (
  id VARCHAR(36) PRIMARY KEY,
  request_key VARCHAR(80) NOT NULL,
  user_id BIGINT NOT NULL,
  event_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  event_title VARCHAR(100) NOT NULL,
  ticket_name VARCHAR(40) NOT NULL,
  sale_mode VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
  venue VARCHAR(100) NOT NULL,
  starts_at TIMESTAMP NOT NULL,
  quantity INT NOT NULL,
  amount_cents INT NOT NULL,
  status VARCHAR(20) NOT NULL,
  expires_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL,
  paid_at TIMESTAMP NULL,
  closed_at TIMESTAMP NULL,
  UNIQUE (user_id, request_key),
  INDEX idx_order_expiry (status, expires_at),
  INDEX idx_order_user_ticket (user_id, ticket_type_id, status),
  FOREIGN KEY (user_id) REFERENCES fc_user(id),
  FOREIGN KEY (event_id) REFERENCES fc_event(id),
  FOREIGN KEY (ticket_type_id) REFERENCES fc_ticket_type(id)
);
CREATE TABLE IF NOT EXISTS fc_ticket (
  id VARCHAR(36) PRIMARY KEY,
  order_id VARCHAR(36) NOT NULL,
  code VARCHAR(64) NOT NULL UNIQUE,
  status VARCHAR(20) NOT NULL,
  checked_at TIMESTAMP NULL,
  checked_by BIGINT NULL,
  FOREIGN KEY (order_id) REFERENCES fc_order(id)
);
CREATE TABLE IF NOT EXISTS fc_stock_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_id VARCHAR(36) NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  action VARCHAR(20) NOT NULL,
  quantity INT NOT NULL,
  created_at TIMESTAMP NOT NULL,
  UNIQUE (order_id, action),
  FOREIGN KEY (order_id) REFERENCES fc_order(id)
);

CREATE TABLE IF NOT EXISTS fc_early_request (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  ticket_type_id BIGINT NOT NULL,
  state VARCHAR(16) NOT NULL,
  order_id VARCHAR(36) UNIQUE,
  reason VARCHAR(160),
  created_at DATETIME(3) NOT NULL,
  next_send DATETIME(3) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  release_due INT NOT NULL DEFAULT 0,
  INDEX idx_early_release (release_due,next_send),
  INDEX idx_early_dispatch (state,next_send),
  INDEX idx_early_ticket (ticket_type_id,state,user_id)
);

CREATE TABLE IF NOT EXISTS fc_early_qualification (
  ticket_type_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  request_id VARCHAR(36) NOT NULL UNIQUE,
  created_at DATETIME(3) NOT NULL,
  PRIMARY KEY(ticket_type_id,user_id)
);

CREATE TABLE IF NOT EXISTS fc_profile (
  user_id BIGINT PRIMARY KEY,
  city VARCHAR(30) NOT NULL,
  bio VARCHAR(500) NOT NULL,
  cover VARCHAR(128),
  FOREIGN KEY (user_id) REFERENCES fc_user(id)
);
CREATE TABLE IF NOT EXISTS fc_media (
  id VARCHAR(36) PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  kind VARCHAR(15) NOT NULL,
  object_key VARCHAR(200) NOT NULL UNIQUE,
  mime VARCHAR(32) NOT NULL,
  state VARCHAR(16) NOT NULL,
  event_id BIGINT,
  created_at DATETIME NOT NULL,
  INDEX idx_media_cleanup (state, created_at)
);

CREATE TABLE IF NOT EXISTS fc_follow (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  organizer_id BIGINT NOT NULL,
  created_at TIMESTAMP NOT NULL,
  INDEX idx_follow_fans (organizer_id,user_id),
  CONSTRAINT uk_follow_pair UNIQUE (user_id, organizer_id),
  FOREIGN KEY (user_id) REFERENCES fc_user(id),
  FOREIGN KEY (organizer_id) REFERENCES fc_user(id)
);

CREATE TABLE IF NOT EXISTS fc_feed (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_id BIGINT NOT NULL UNIQUE,
  organizer_id BIGINT NOT NULL,
  published_at BIGINT NOT NULL,
  INDEX idx_feed_organizer (organizer_id, published_at),
  FOREIGN KEY (event_id) REFERENCES fc_event(id),
  FOREIGN KEY (organizer_id) REFERENCES fc_user(id)
);

CREATE TABLE IF NOT EXISTS fc_feed_inbox (
  user_id BIGINT NOT NULL,
  feed_id BIGINT NOT NULL,
  follow_id BIGINT NOT NULL,
  read_at DATETIME(3) NULL,
  INDEX idx_inbox_unread (user_id, read_at, feed_id),
  PRIMARY KEY (user_id, feed_id),
  INDEX idx_inbox_delivery (feed_id, user_id),
  FOREIGN KEY (feed_id) REFERENCES fc_feed(id),
  FOREIGN KEY (user_id) REFERENCES fc_user(id)
);

CREATE TABLE IF NOT EXISTS fc_feed_push_task (
  feed_id BIGINT PRIMARY KEY,
  state VARCHAR(12) NOT NULL,
  last_user_id BIGINT NOT NULL DEFAULT 0,
  delivered INT NOT NULL DEFAULT 0,
  total INT NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  failures INT NOT NULL DEFAULT 0,
  next_send BIGINT NOT NULL,
  owner_token VARCHAR(36),
  INDEX idx_feed_retry (state, next_send),
  FOREIGN KEY (feed_id) REFERENCES fc_feed(id)
);

CREATE TABLE IF NOT EXISTS fc_user_sign (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  sign_date DATE NOT NULL,
  UNIQUE KEY uk_user_day (user_id, sign_date)
);
CREATE TABLE IF NOT EXISTS fc_point_account (
  user_id BIGINT PRIMARY KEY,
  balance BIGINT NOT NULL,
  last_sign DATE NOT NULL,
  streak INT NOT NULL
);
CREATE TABLE IF NOT EXISTS fc_point_record (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  sign_date DATE NOT NULL,
  points INT NOT NULL,
  bonus INT NOT NULL,
  UNIQUE KEY uk_sign_reward (user_id, sign_date)
);
