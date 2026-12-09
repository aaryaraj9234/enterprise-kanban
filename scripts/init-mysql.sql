-- Run once as MySQL root/admin to provision the Enterprise Kanban schema & app user
CREATE DATABASE IF NOT EXISTS enterprise_kanban
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'kanban_app'@'localhost' IDENTIFIED BY 'change_me_strong_password';
GRANT ALL PRIVILEGES ON enterprise_kanban.* TO 'kanban_app'@'localhost';
FLUSH PRIVILEGES;
