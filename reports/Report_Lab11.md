# Звіт за групове завдання 11

## Мета та архітектура безпеки

Для керування службовими endpoint-ами використано окремий `SecurityFilterChain` у [ActuatorSecurityConfiguration.java](../server/src/main/java/server/actuator/ActuatorSecurityConfiguration.java). Він має порядок `0` і застосовується до `EndpointRequest.toAnyEndpoint()`. Для `health` дозволений анонімний доступ; усі інші відкриті Actuator endpoint-и вимагають роль `ADMIN`. Автентифікація відбувається через HTTP Basic без сесії, CSRF вимкнений лише для цього stateless ланцюга.

Адміністратор створюється як `UserDetails` у `InMemoryUserDetailsManager` лише для Actuator. Ім'я береться з `ACTUATOR_ADMIN_USER` (типове значення `admin`), пароль — з `ACTUATOR_ADMIN_PASSWORD`. У базі користувачів немає глобальних ролей; відокремлений обліковий запис не змінює `UserDetailsService` бізнес-API, модель `User`, seed-дані та їхні тести. У dev/test є пароль за замовчуванням; у prod потрібна змінна `ACTUATOR_ADMIN_PASSWORD` без fallback.

| Порядок | Ланцюг | Правила |
|---:|---|---|
| 0 | `/actuator/**` | `health` публічний; інші endpoint-и вимагають `ADMIN`; HTTP Basic, без сесії |
| 1 | `/api/**` | окремий API/JWT ланцюг; login і registration відкриті згідно з правилами API, інші запити потребують токен |
| 2 | Swagger і H2, лише поза `prod` | `toolsFilterChain`, вимикається у профілі `prod` |
| 3 | Сторінки застосунку | форма входу та веб-автентифікація |

У [application.properties](../server/src/main/resources/application.properties) через `management.endpoints.web.exposure.include` назовні експонуються лише `health,loggers`. Отже, `/actuator/env` не є доступним endpoint-ом; `health` показує деталі лише авторизованому адміністратору. Prod-конфігурація [application-prod.properties](../server/src/main/resources/application-prod.properties) вимикає Swagger/OpenAPI та H2 і вимагає секрети з оточення.

## Перевірка блокування

Наведені нижче результати підтверджені інтеграційним тестом `ActuatorSecurityTest` на Spring Security ланцюгах. 

| Запит | Очікувана/перевірена відповідь |
|---|---|
| `GET /actuator/health` без облікових даних | `200 OK`, статус `UP`, без деталей компонентів |
| `GET /actuator/loggers` без облікових даних | `401 Unauthorized` |
| `GET /actuator/loggers` з паролем адміністратора | `200 OK` |
| `GET /actuator/loggers` з бізнес-користувачем `owner@example.com` | `401 Unauthorized` |
| `GET /actuator/env` з адміністратором | endpoint не повертає `200`; він не експонований. За домовленістю перевірка браузером може спершу показати `302` на `/login`, а після входу форма завершується `404` |
| `GET /api/devices` без JWT | `401 Unauthorized` |


## Зміна рівня логування

`LogLevelChangeTest` перевіряє сценарій без перезапуску: до перемикання діагностичного повідомлення немає; адміністратор встановлює рівень `DEBUG` для `server.executions`; запит на виконання команди повертає успішний результат і виводить діагностичний рядок `DEBUG … Виконання команди …`; у `finally` тест скидає налаштований рівень у `null`. Анонімний POST до logger endpoint повертає `401` і не змінює рівень. Це підтверджено тестом із захопленням логів, але не окремим live-сценарієм через `curl.exe`.

Приклад тіла для зміни рівня у PowerShell (збережіть JSON як `body.json`):

```json
{"configuredLevel":"DEBUG"}
```

```powershell
curl.exe -i -u "$env:ACTUATOR_ADMIN_USER`:$env:ACTUATOR_ADMIN_PASSWORD" `
  -H "Content-Type: application/json" `
  --data-binary "@body.json" `
  http://localhost:8080/actuator/loggers/server.executions
```


## Результати тестів

Запуск цільових інтеграційних тестів:

```powershell
.\gradlew.bat :server:test --tests "server.integration.Actuator*" --tests "server.integration.LogLevel*"
```


## Повторення перевірки в PowerShell


```powershell
$base = "http://localhost:8080"
curl.exe -s -o NUL -w "health anonymous: %{http_code}`n" "$base/actuator/health"
curl.exe -s -o NUL -w "loggers anonymous: %{http_code}`n" "$base/actuator/loggers"
curl.exe -s -u "$env:ACTUATOR_ADMIN_USER`:$env:ACTUATOR_ADMIN_PASSWORD" -o NUL -w "loggers admin: %{http_code}`n" "$base/actuator/loggers"
curl.exe -s -u "$env:ACTUATOR_ADMIN_USER`:$env:ACTUATOR_ADMIN_PASSWORD" -o NUL -w "env admin: %{http_code}`n" "$base/actuator/env"
curl.exe -s -o NUL -w "devices anonymous: %{http_code}`n" "$base/api/devices"
```


## Ризики, що лишилися

- HTTP Basic безпечний лише поверх HTTPS; Ngrok надає HTTPS, а локальний запит не виходить за межі комп'ютера.
- Немає обмеження кількості спроб підбору пароля.
- Actuator працює на тому самому порту, що й API; лекція рекомендує окремий порт (слайди 49–50).
- Пароль адміністратора зберігається у `.env` і змінних середовища; ці значення є секретами.
- Анонімний `health` endpoint доступний з Інтернету.
- Адміністратор один, спільний для команди та зберігається в пам'яті процесу.

