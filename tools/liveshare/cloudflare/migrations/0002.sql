UPDATE catches
SET data = json_remove(data, '$.lat', '$.lon')
WHERE install_id IN (SELECT id FROM installs WHERE share_position = 0);
