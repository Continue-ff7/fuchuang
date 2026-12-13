CREATE TABLE IF NOT EXISTS fc_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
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
