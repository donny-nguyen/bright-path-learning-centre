-- A second database so the tests never touch the one you run the app on.
CREATE DATABASE IF NOT EXISTS brightpath_test;
GRANT ALL PRIVILEGES ON brightpath_test.* TO 'brightpath'@'%';
