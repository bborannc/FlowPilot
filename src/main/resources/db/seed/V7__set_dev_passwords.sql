UPDATE employees e
SET password_hash = seed.hash
FROM (VALUES
    ('gokhan.manager@company.com', '{bcrypt}$2a$10$JupNNIqzAzMbccePjbGfv.LTaj40BAA0nVZ0GQd9sevGl8Dn9hAgi'),
    ('ayse.hr@company.com', '{bcrypt}$2a$10$WLsicMMG.5EhAQmkNZNX8.K2sPlgOXSv6PyXT4cukc8.0/bSec/3W'),
    ('mehmet.finance@company.com', '{bcrypt}$2a$10$fqSE.uvSyZWG5HDoPibq2uTt8EbivUHgEcakSDFKF.sZmWD/w8clG'),
    ('boran.employee@company.com', '{bcrypt}$2a$10$bOoBoK8s2pDHuPL941yGAOgdxK34NFhPgo2FMZpoirGIMmWGdvZ7a'),
    ('can.destek@flowpilot.com', '{bcrypt}$2a$10$o601S.Q68eWeb/aNdlcqY.DmzJgiw.2Z3VUbe/17.amxWl2o6Irsa')
) AS seed(email, hash)
WHERE e.email = seed.email AND NULLIF(trim(e.password_hash), '') IS NULL;
