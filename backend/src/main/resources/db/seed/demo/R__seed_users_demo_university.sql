-- R__seed_users_demo_university.sql
-- Description: University-wide sample data for a deployed demo; created only when DEMO_PASSWORD_HASH is set:
--              120 fictional employees in three departments of each of the twelve faculties, a fixed number of
--              approved awards per faculty in 2017-2021 and 2022-2026 (IPTCS grows, FPPSW lags, FE leads),
--              eight personal awards of employee.fmi and four pending awards outside FMI. No documents.
--              Runs after R__seed_users_demo.sql (repeatables run in description order).
-- Author: Stefan Kostyk
-- Date: 2026-12-08

CREATE TEMPORARY TABLE seed_demo_faculties (
    org_id BIGINT PRIMARY KEY,
    members INT NOT NULL,
    current_awards INT NOT NULL,
    previous_awards INT NOT NULL
) ON COMMIT DROP;

INSERT INTO seed_demo_faculties VALUES
    (2, 10, 25, 24), (3, 12, 31, 10), (4, 9, 22, 23), (5, 9, 23, 22), (6, 10, 52, 48), (7, 10, 25, 26),
    (8, 10, 26, 24), (9, 10, 30, 30), (10, 12, 9, 10), (11, 9, 22, 21), (12, 10, 25, 25), (13, 9, 23, 22);

CREATE TEMPORARY TABLE seed_demo_departments ON COMMIT DROP AS
SELECT o.org_id, o.parent_org_id, o.rn, o.name_uk, f.name_uk AS faculty_name_uk, lower(f.code) AS faculty_code
FROM (
    SELECT org_id, parent_org_id, name_uk, row_number() OVER (PARTITION BY parent_org_id ORDER BY org_id) AS rn
    FROM organizations
    WHERE org_type = 'DEPARTMENT'
) o
JOIN organizations f ON f.org_id = o.parent_org_id
JOIN seed_demo_faculties sf ON sf.org_id = f.org_id
WHERE o.rn <= 3;

CREATE TEMPORARY TABLE seed_demo_people ON COMMIT DROP AS
SELECT d.faculty_code || '.' || s.latin || i.n || '@demo.example' AS email_address, fn.name AS first_name,
       s.name AS last_name, d.org_id AS organization_id, f.org_id AS faculty_id, i.n AS idx
FROM seed_demo_faculties f
CROSS JOIN LATERAL generate_series(1, f.members) AS i(n)
JOIN seed_demo_departments d ON d.parent_org_id = f.org_id AND d.rn = (i.n - 1) % 3 + 1
JOIN (VALUES
    (0, 'Бойко', 'boiko'), (1, 'Коваленко', 'kovalenko'), (2, 'Олійник', 'oliinyk'), (3, 'Шевченко', 'shevchenko'),
    (4, 'Поліщук', 'polishchuk'), (5, 'Лисенко', 'lysenko'), (6, 'Гуменюк', 'humeniuk'), (7, 'Марчук', 'marchuk'),
    (8, 'Остапчук', 'ostapchuk'), (9, 'Чорней', 'chornei'), (10, 'Руснак', 'rusnak'), (11, 'Ткач', 'tkach'),
    (12, 'Попович', 'popovych'), (13, 'Яковчук', 'yakovchuk'), (14, 'Гордійчук', 'hordiichuk'),
    (15, 'Козак', 'kozak'), (16, 'Мороз', 'moroz'), (17, 'Павлюк', 'pavliuk'), (18, 'Семенюк', 'semeniuk'),
    (19, 'Кравчук', 'kravchuk')
) AS s(k, name, latin) ON s.k = (i.n * 3 + f.org_id * 7) % 20
JOIN (VALUES
    (0, 'Олександр'), (1, 'Наталія'), (2, 'Іван'), (3, 'Оксана'), (4, 'Віктор'), (5, 'Юлія'), (6, 'Михайло'),
    (7, 'Ганна'), (8, 'Тарас'), (9, 'Лариса'), (10, 'Роман'), (11, 'Катерина'), (12, 'Степан'), (13, 'Софія'),
    (14, 'Ярослав'), (15, 'Христина'), (16, 'Остап'), (17, 'Діана'), (18, 'Георгій'), (19, 'Вікторія')
) AS fn(k, name) ON fn.k = (i.n * 7 + f.org_id) % 20
WHERE '${demo_password_hash}' <> '';

INSERT INTO users (email_address, first_name, last_name, password_hash, account_status, organization_id)
SELECT p.email_address, p.first_name, p.last_name, '${demo_password_hash}', 'ACTIVE', p.organization_id
FROM seed_demo_people p
ON CONFLICT (email_address) DO NOTHING;

INSERT INTO user_roles (user_id, organization_id, role_type, valid_from)
SELECT u.user_id, p.organization_id, 'EMPLOYEE', DATE '2026-09-01'
FROM seed_demo_people p
JOIN users u ON u.email_address = p.email_address
WHERE NOT EXISTS (
    SELECT 1 FROM user_roles ur
    WHERE ur.user_id = u.user_id AND ur.role_type = 'EMPLOYEE' AND ur.organization_id = p.organization_id
);

INSERT INTO consent_records (user_id, consent_type, consent_version, is_granted, granted_at)
SELECT u.user_id, c.consent_type, '1.2', TRUE, TIMESTAMPTZ '2026-10-15 09:00:00+03'
FROM seed_demo_people p
JOIN users u ON u.email_address = p.email_address
CROSS JOIN (VALUES ('DATA_PROCESSING'), ('ANALYTICS')) AS c(consent_type)
WHERE (c.consent_type = 'DATA_PROCESSING' OR p.idx % 3 <> 0)
  AND NOT EXISTS (
    SELECT 1 FROM consent_records cr WHERE cr.user_id = u.user_id AND cr.consent_type = c.consent_type
);

CREATE TEMPORARY TABLE seed_demo_awards ON COMMIT DROP AS
SELECT p.email_address, a.seq, a.year,
       k.title || CASE WHEN k.kind = 8 THEN '' ELSE ' ' || tp.en END || ', ' || a.year AS title,
       k.title_uk || CASE WHEN k.kind = 8 THEN '' ELSE ' ' || tp.uk END || ', ' || a.year AS title_uk,
       k.category_id,
       CASE k.kind WHEN 0 THEN d.name_uk WHEN 1 THEN d.faculty_name_uk ELSE k.awarding_organization END
           AS awarding_organization,
       make_date(a.year, 1 + (a.seq * 7 + p.faculty_id::INT) % 10, 1 + (a.seq * 3 + p.idx) % 27) AS award_date,
       CASE (a.seq + a.year) % 5 WHEN 0 THEN 'PUBLIC' WHEN 1 THEN 'UNIVERSITY' ELSE 'PRIVATE' END AS visibility,
       'APPROVED' AS status
FROM seed_demo_faculties f
CROSS JOIN LATERAL (
    SELECT n.n AS seq, 2022 + ((n.n - 1) / f.members + (n.n - 1) % f.members) % 5 AS year
    FROM generate_series(1, f.current_awards) AS n(n)
    UNION ALL
    SELECT 100 + n.n, 2017 + ((n.n - 1) / f.members + (n.n - 1) % f.members) % 5
    FROM generate_series(1, f.previous_awards) AS n(n)
) a
JOIN seed_demo_people p ON p.faculty_id = f.org_id AND p.idx = (a.seq % 100 - 1) % f.members + 1
JOIN seed_demo_departments d ON d.org_id = p.organization_id
JOIN (VALUES
    (0, 'Department appreciation', 'Подяка кафедри', 41, NULL),
    (1, 'Faculty teaching award', 'Факультетська педагогічна нагорода', 31, NULL),
    (2, 'University excellence award', 'Нагорода університетської досконалості', 21,
     'Чернівецький національний університет імені Юрія Федьковича'),
    (3, 'Best teacher of the university', 'Найкращий викладач університету', 22,
     'Чернівецький національний університет імені Юрія Федьковича'),
    (4, 'Letter of thanks of the regional state administration', 'Подяка обласної державної адміністрації', 81,
     'Чернівецька обласна державна адміністрація'),
    (5, 'Regional science prize', 'Обласна премія в галузі науки', 83, 'Чернівецька обласна рада'),
    (6, 'Letter of thanks of the Ministry', 'Подяка Міністерства освіти і науки', 13,
     'Міністерство освіти і науки України'),
    (7, 'National teaching excellence diploma', 'Диплом за педагогічну майстерність', 15,
     'Міністерство освіти і науки України'),
    (8, 'Best paper of an international conference', 'Найкраща доповідь міжнародної конференції', 3,
     'International Academic Conference Board'),
    (9, 'City council recognition', 'Відзнака міської ради', 71, 'Чернівецька міська рада')
) AS k(kind, title, title_uk, category_id, awarding_organization) ON k.kind = (a.seq + p.idx * 3 + f.org_id) % 10
JOIN (VALUES
    (0, 'for research', 'за наукову роботу'),
    (1, 'for teaching excellence', 'за педагогічну майстерність'),
    (2, 'for student mentoring', 'за підготовку студентів'),
    (3, 'for international cooperation', 'за міжнародну співпрацю'),
    (4, 'for methodological work', 'за методичну роботу')
) AS tp(topic, en, uk) ON tp.topic = (a.seq * 2 + f.org_id) % 5;

INSERT INTO seed_demo_awards
SELECT p.email_address, 200 + v.k, 2026,
       v.title || ', 2026', v.title_uk || ', 2026', v.category_id, v.awarding_organization,
       make_date(2026, 11, 2 + v.k * 3), 'PRIVATE', 'PENDING'
FROM (VALUES
    (1, 2, 'Letter of thanks of the Ministry for the summer school', 'Подяка Міністерства освіти і науки за літню школу',
     13, 'Міністерство освіти і науки України'),
    (2, 6, 'Regional science prize for young economists', 'Обласна премія молодим економістам', 83,
     'Чернівецька обласна рада'),
    (3, 8, 'Best paper of an international history conference', 'Найкраща доповідь міжнародної історичної конференції',
     3, 'International Academic Conference Board'),
    (4, 12, 'City council recognition for the literary festival', 'Відзнака міської ради за літературний фестиваль',
     71, 'Чернівецька міська рада')
) AS v(k, faculty_id, title, title_uk, category_id, awarding_organization)
JOIN seed_demo_people p ON p.faculty_id = v.faculty_id AND p.idx = 1;

INSERT INTO seed_demo_awards
SELECT 'employee.fmi@demo.example', 300 + v.k, extract(year FROM v.award_date)::INT, v.title, v.title_uk,
       v.category_id, v.awarding_organization, v.award_date, v.visibility, 'APPROVED'
FROM (VALUES
    (1, 'Department appreciation for the algebra course', 'Подяка кафедри за курс алгебри', 41,
     'Кафедра алгебри та інформатики', DATE '2018-06-20', 'PRIVATE'),
    (2, 'Faculty teaching award', 'Факультетська педагогічна нагорода', 31, 'Факультет математики та інформатики',
     DATE '2020-05-14', 'UNIVERSITY'),
    (3, 'Best teacher of the university', 'Найкращий викладач університету', 22,
     'Чернівецький національний університет імені Юрія Федьковича', DATE '2021-10-01', 'PUBLIC'),
    (4, 'Regional science prize for young scientists', 'Обласна премія молодим ученим', 83,
     'Чернівецька обласна рада', DATE '2022-12-08', 'PUBLIC'),
    (5, 'Letter of thanks of the Ministry of Education and Science', 'Подяка Міністерства освіти і науки України', 13,
     'Міністерство освіти і науки України', DATE '2023-04-18', 'PUBLIC'),
    (6, 'Best paper of the International Conference on Algebra', 'Найкраща доповідь Міжнародної конференції з алгебри',
     3, 'International Algebra Society', DATE '2024-07-05', 'PRIVATE'),
    (7, 'University research achievement', 'Наукові досягнення університету', 23,
     'Чернівецький національний університет імені Юрія Федьковича', DATE '2025-03-12', 'UNIVERSITY'),
    (8, 'Diploma of the Ministry of Education and Science', 'Грамота Міністерства освіти і науки України', 13,
     'Міністерство освіти і науки України', DATE '2026-06-15', 'PRIVATE')
) AS v(k, title, title_uk, category_id, awarding_organization, award_date, visibility);

INSERT INTO awards (user_id, organization_id, title, title_uk, status, category_id, awarding_organization,
                    award_date, verification_badge, visibility, impact_score, creation_key)
SELECT u.user_id, u.organization_id, a.title, a.title_uk, a.status, a.category_id, a.awarding_organization,
       a.award_date, FALSE, a.visibility, fn_calculate_impact_score(a.category_id),
       md5('demo-seed:' || a.email_address || ':' || a.seq)::UUID
FROM seed_demo_awards a
JOIN users u ON u.email_address = a.email_address
ON CONFLICT (user_id, creation_key) WHERE creation_key IS NOT NULL DO NOTHING;

INSERT INTO award_requests (award_id, submitter_id, status, current_level, submitted_at, deadline, completed_at)
SELECT aw.award_id, aw.user_id,
       CASE a.status WHEN 'PENDING' THEN 'SUBMITTED' ELSE a.status END,
       'FACULTY_SECRETARY',
       CASE a.status WHEN 'PENDING' THEN TIMESTAMPTZ '2026-12-07 10:00:00+02' + make_interval(hours => a.seq % 4)
                     ELSE aw.award_date + TIME '10:00' END,
       CASE a.status WHEN 'PENDING' THEN TIMESTAMPTZ '2026-12-23 18:00:00+02' END,
       CASE a.status WHEN 'PENDING' THEN NULL ELSE aw.award_date + INTERVAL '3 days' + TIME '12:00' END
FROM awards aw
JOIN users u ON u.user_id = aw.user_id
JOIN seed_demo_awards a
    ON a.email_address = u.email_address
   AND aw.creation_key = md5('demo-seed:' || a.email_address || ':' || a.seq)::UUID
WHERE NOT EXISTS (SELECT 1 FROM award_requests r WHERE r.award_id = aw.award_id);
