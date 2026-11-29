# Звіт за 3–4 пункти групового завдання 12

## Архітектура планувальника

Застосунок запускає шість Spring `@Scheduled` задач. На кожному вузлі локально працює пул планувальника з чотирма потоками (`spring.task.scheduling.pool.size=4`), щоб окремі задачі не блокували єдиний стандартний потік Spring. Три діагностичні задачі виконуються на кожному інстансі й пишуть стан саме свого вузла. Три задачі, що мають змінювати спільний стан лише один раз на кластер, захищено ShedLock.

`SchedulingConfiguration` вмикає scheduling і ShedLock. `JdbcTemplateLockProvider` використовує спільну PostgreSQL та час БД (`usingDbTime()`), а таблиця `shedlock` містить `name` (первинний ключ), `lock_until`, `locked_at`, `locked_by`. `locked_by` задається назвою інстансу; час із БД уникає залежності від розсинхронізованих системних годинників вузлів.

| ID | Задача | Розклад за замовчуванням | ShedLock | Поведінка при двох інстансах / безпека повтору |
|---|---|---|---|---|
| S1 | `EntityCountsTask.logEntityCounts` | початкова затримка 20 с, далі fixed rate 30 с | Ні | Обидва вузли незалежно читають кількості та логують; операція лише читає БД. |
| S2 | `DatabasePingTask.pingDatabase` | cron `0 */5 * * * *`, `Europe/Kyiv` | Ні | Кожен вузол перевіряє власне DB-з'єднання та логуює результат; стан не змінюється. |
| S3 | `SystemDiagnosticsTask.logSystemDiagnostics` | початкова затримка 30 с, далі fixed delay 60 с | Ні | Кожен вузол логуює власні пам'ять і потоки; вузлові метрики не дублюють спільні дані. |
| L1 | `ExecutionDailyStatsTask.aggregateYesterday` | щодня о 03:00, `Europe/Kyiv` | `ExecutionDailyStats`, least 1 хв, most 10 хв | Перераховує значення для дня/статусу й оновлює існуючі рядки. Унікальність `(stat_date,status)` та upsert-поведінка роблять повтор безпечним. |
| L2 | `ExecutionRetentionTask.purgeOldExecutions` | щодня о 03:30, `Europe/Kyiv` | `ExecutionRetention`, least 1 хв, most 30 хв | Видаляє завершені виконання до cutoff; повторне видалення тих самих рядків нешкідливе. |
| L3 | `OrphanDeviceReportTask.reportDevicesWithoutOwner` | щогодини на початку години, `Europe/Kyiv` | `OrphanDeviceReport`, least 1 хв, most 10 хв | Читає й повідомляє про пристрої без власника; не змінює БД, повтор безпечний, блокування забезпечує один кластерний звіт. |

`lockAtMostFor` має перевищувати максимальну тривалість відповідної задачі. `lockAtLeastFor=PT1M` не дозволяє негайно повторити задачу через короткий інтервал демонстраційного розкладу.

## Налаштування двох інстансів

У [docker-compose.yml](../docker-compose.yml) порт сервера опубліковано діапазоном `127.0.0.1:8080-8081:8080`; інстанси підключаються до однієї служби PostgreSQL `db` і того самого тому `pgdata`. [docker-compose.demo.yml](../docker-compose.demo.yml) є лише override для перевірки: задає початкові затримки 2–3 секунди, fixed інтервали 20 секунд і cron `*/20 * * * * *` (шість полів Spring cron), щоб побачити задачі за кілька хвилин. Значення за замовчуванням у `@Scheduled` лишаються придатними для звичайного запуску.

Перший запуск робиться одним інстансом і очікується його healthcheck. Лише після цього сервіс масштабується до двох, щоб уникнути гонки первинного `ddl-auto=update` та seed:

```powershell
docker compose -f docker-compose.yml -f docker-compose.demo.yml up -d --build --scale server=1
docker compose -f docker-compose.yml -f docker-compose.demo.yml ps
# Дочекатися Healthy у db і статусу Up у server, потім:
docker compose -f docker-compose.yml -f docker-compose.demo.yml up -d --scale server=2
docker compose -f docker-compose.yml -f docker-compose.demo.yml ps
docker compose -f docker-compose.yml -f docker-compose.demo.yml logs -f server
```

`docker-compose.yml` потребує `.env` зі значеннями `POSTGRES_PASSWORD`, `JWT_SECRET` та `ACTUATOR_ADMIN_PASSWORD`. Секрети не включати в знімки чи архів. Для SQL-консолі:

```powershell
docker compose -f docker-compose.yml -f docker-compose.demo.yml exec db psql -U smarthome -d smarthome -c "select * from shedlock order by name;"
docker compose -f docker-compose.yml -f docker-compose.demo.yml exec db psql -U smarthome -d smarthome -c "select stat_date, status, count(*) from execution_daily_stats group by stat_date, status order by stat_date, status;"
```

## Результати перевірки двох інстансів

Перевірка повинна підтвердити в `docker compose logs -f server`, що S1–S3 з'являються в логах обох контейнерів, тоді як для кожного вікна запуску L1–L3 повідомлення є тільки в одному. У `shedlock` мають з'являтися назви замків із `locked_by` та `lock_until`. Після кількох запусків L1 в `execution_daily_stats` для конкретної пари дня та статусу має бути один рядок; унікальний ключ `(stat_date,status)` не дозволяє дублювати пару.

Щоб перевірити відновлення після зупинки власника замка, визначте контейнер із `locked_by`, зупиніть саме його та дочекайтеся `lock_until`; другий вузол має виконати наступний запуск після спливу замка:

У масштабованому Compose визначте конкретне ім'я контейнера через `docker compose -f docker-compose.yml -f docker-compose.demo.yml ps`, звірте його з `locked_by` у таблиці та зупиніть саме цей контейнер: `docker stop <container-name>`. Не виконуйте `docker compose stop server`, бо воно зупинить обидва репліки сервісу. Дочекайтеся завершення `lock_until` та спостерігайте наступний запуск у логах другого інстансу. `lockAtMostFor` не дорівнює гарантії виконання рівно один раз.

**Фактичний стан у середовищі підготовки:** live-сценарій з двома контейнерами і SQL-результати не отримано. `docker compose ps` зупиняється під час читання `.env`, бо `ACTUATOR_ADMIN_PASSWORD` не задано; файл `.env` не редагувався, щоб не змінювати локальний секрет користувача. Тому немає справжніх знімків логів/SQL для S1–S3, L1–L3, `shedlock` і `execution_daily_stats`. Їх потрібно зняти під час повторення сценарію і зберегти до `reports/screenshots/lab12/`.

Перевірка збірки: `.\gradlew.bat clean check` має завершитися `BUILD SUCCESSFUL`; термінальний знімок результату потрібно додати до `reports/screenshots/lab12/`.

## Ризики, що лишилися

- ShedLock не гарантує «рівно один раз»: після `lockAtMostFor` інший вузол може запустити задачу, навіть якщо попередній виклик ще працює.
- Значення `lockAtMostFor` має перевищувати тривалість задачі; довга операція може перетнути час завершення замка.
- `@Scheduled` не зберігає чергу запусків: якщо процес упав у запланований час, цей запуск може бути втрачений.
- Одночасний перший старт двох інстансів може спричинити гонку при `spring.jpa.hibernate.ddl-auto=update` та seed-ініціалізації.
- H2 у пам'яті є окремою базою на кожен процес і не підходить для кількох інстансів; потрібна спільна PostgreSQL.
