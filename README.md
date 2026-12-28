# 🚀 FlowPilot - Dynamic Approval Engine Backend

FlowPilot, kurum içi dinamik onay süreçlerini (Satın Alma, İzin, Harcama vb.) esnek, ölçeklenebilir ve izlenebilir bir şekilde yönetmek üzere geliştirilmiş Spring Boot tabanlı bir onay motoru backend sistemidir.

---

## 🛠️ Teknoloji Yığını (Tech Stack)

* **Java Version:** 25
* **Framework:** Spring Boot 4.1.0
* **Database:** PostgreSQL 18.4
* **Migration Tool:** Flyway
* **Testing:** Testcontainers (PostgreSQL 16), JUnit 5, AssertJ
* **ORM:** Spring Data JPA / Hibernate 7
* **Build Tool:** Maven
* **Lombok:** Boilerplate kod azaltımı için kullanıldı.

---

## JWT ve çalışma profilleri

Tüm profillerde JWT_SECRET ortam değişkenine en az 32 rastgele baytın Base64 karşılığını verin (örneğin `openssl rand -base64 32`). Anahtarı repoya eklemeyin. JWT_EXPIRATION saniye cinsindendir ve varsayılanı 3600 saniyedir. POST /api/auth/login yanıtındaki expiresIn aynı süreyi gösterir.

Yerel geliştirme için SPRING_PROFILES_ACTIVE=local ayarlayın. Swagger UI ve OpenAPI belgeleri yalnızca local profilinde açıktır.

## ⚙️ Uygulama Konfigürasyonu ve Ortam Değişkenleri (Environment Variables)

Güvenlik standartları gereği (12-Factor App) veritabanı bağlantı bilgileri kod içerisine hardcode yazılmamış, ortam değişkenleri (Environment Variables) üzerinden okunacak şekilde yapılandırılmıştır.

| Değişken Adı | Açıklama | Lokal Varsayılan Değer |
| :--- | :--- | :--- |
| `DB_URL` | PostgreSQL JDBC Bağlantı Adresi
| `DB_USERNAME` | Veritabanı Kullanıcı Adı 
| `DB_PASSWORD` | Veritabanı Şifresi 
| `SPRING_PROFILES_ACTIVE` | Aktif Spring Profili 

---

## 🏗️ Veritabanı Mimarısı ve Flyway Migration Stratejisi

Veritabanı şema yönetimi ve versiyon kontrolü **Flyway** ile otomatize edilmiştir. Hibernate'in otomatik DDL üretimi kapatılmış, şema doğrulaması için `spring.jpa.hibernate.ddl-auto=validate` kuralı benimsenmiştir.

### Migration Dosya Yapısı

V3, V4 ve V7 yalnızca local/test profillerinde db/seed klasöründen yüklenir. V6 tüm ortamlarda IT_SUPPORT rolünü ekler. V7 yalnızca boş parolaları doldurur. Yerel örnek giriş için `boran.employee@company.com` ve `FlowPilotDev!42` kullanın. Profil başına ayrı veritabanı kullanın.

Eski üretim veritabanlarında V3/V4 uygulanmışsa yeni yapılandırma öncesinde Flyway geçmişini ve örnek hesapları inceleyin. Dosyaları taşımak mevcut kayıtları silmez ve eksik migration doğrulama hatası oluşabilir.

* **`V1__init_schema.sql`**: Veritabanı tablolarının (`departments`, `roles`, `employees`, `requests`, `request_details`, `approval_steps`, `approval_histories`), `FOREIGN KEY` ilişkilerinin, performans indekslerinin ve kısıtlamaların (Constraints) tanımlandığı ana DDL script'idir.
* **`V2__insert_lookup_data.sql`**: Üretim (Production) ortamı için zorunlu olan temel statik tanım verilerini (`departments` ve `roles`) içerir.
* **`V3__insert_dev_seed_data.sql`**: Yalnızca `local` ve `test` ortamlarında kullanılacak örnek test kullanıcılarını (Yönetici, İK, Finans, Çalışan) içerir. Hardcoded ID kullanımı yerine ilişkiler `email` ve `name` alanları üzerinden **alt sorgular (subqueries)** ile dinamik olarak bağlanmıştır.

### Performans ve Veri Bütünlüğü Kısıtlamaları (Indexes & Constraints)

* **Indeksler:** Sorgu performansını optimize etmek amacıyla tüm `FOREIGN KEY` alanlarına (`department_id`, `role_id`, `manager_id`, `employee_id`, `request_id`, `assigned_employee_id`) ve sık sorgulanan durumlara (`status`) B-Tree indeks eklenmiştir.
* **Unique Constraints:**
  * `approval_steps`: Aynı talepte iki onay adımının aynı sıra numarasına sahip olmasını engellemek için `(request_id, step_order)` UNIQUE tanımlanmıştır.
  * `request_details`: Her talepte aynı detay anahtarının yalnızca bir kez bulunabilmesi için `(request_id, detail_key)` UNIQUE tanımlanmıştır.

---

## 🏛️ Mimari Kararlar (Architecture Decision Records - ADR)

### 1. Employee - Role İlişki Modeli
* **Karar:** Projenin mevcut MVP gereksinimleri doğrultusunda her çalışan organizasyonel şemada tek bir birincil role (`EMPLOYEE`, `MANAGER`, `HR`, `FINANCE`) sahip olacak şekilde `@ManyToOne` ilişkisiyle modellenmiştir.
* **Gelecek Esnekliği:** İlerleyen aşamalarda bir kullanıcının birden fazla role sahip olması (Çoklu Yetkilendirme/RBAC) gerekirse, veritabanı mimarisi `employee_roles` ara tablosu ve `@ManyToMany` ilişkisine kolayca refactor edilecek esneklikte kurgulanmıştır.

### 2. Enum Kullanımı ve Tip Güvenliği
* Veritabanı ve Java katmanı arasındaki uyumsuzlukları ve hatalı veri girişlerini önlemek için String alanlar yerine `@Enumerated(EnumType.STRING)` anotasyonuyla Enum sınıfları tercih edilmiştir:
  * `Request.requestType` $\rightarrow$ `RequestType` (`PURCHASE`, `LEAVE`, `EXPENSE`)
  * `Request.status` $\rightarrow$ `RequestStatus` (`PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`)
  * `Request.priority` $\rightarrow$ `RequestPriority` (`LOW`, `MEDIUM`, `HIGH`, `URGENT`)
  * `ApprovalStep.status` $\rightarrow$ `StepStatus` (`PENDING`, `APPROVED`, `REJECTED`, `SKIPPED`)
  * `ApprovalHistory.action` $\rightarrow$ `ApprovalAction` (`CREATED`, `APPROVED`, `REJECTED`, `DELEGATED`)

### 3. Profil Bazlı Konfigürasyon Yönetimi
* Konsol loglarını kirleten `show-sql` ve `format_sql` gibi geliştirme odaklı JPA konfigürasyonları ortak `application.properties` dosyasından çıkarılarak `application-local.properties` profiline taşınmıştır.

---

## 🧪 Entegrasyon Testleri (Testcontainers)

Projede veritabanı migration'larının doğruluğunu test etmek amacıyla `FlywayMigrationIntegrationTest` yazılmıştır. Bu test:
* Arka planda geçici bir **PostgreSQL 16 Docker konteyneri** başlatır.
* `V1`, `V2` ve `V3` migration script'lerini sıfır bir veritabanı üzerinde sırasıyla koşturur.
* Tüm migration'ların başarıyla uygulandığını ve veritabanının `v3` sürümüne pürüzsüz ulaştığını doğrular.

---

## 🚀 Yerel Ortamda Çalıştırma (Quick Start)

1. **PostgreSQL Veritabanını Hazırlayın:**
   ```sql
   CREATE DATABASE dynamic_approval_db;

### 📋 Talep Tipleri (Request Types)
* `LEAVE`: İzin Talebi (Zorunlu Detay: `totalDays`)
* `SALARY_ADVANCE`: Maaş Avansı Talebi (Zorunlu Detay: `amount`)
* `SOFTWARE_LICENSE`: Yazılım Lisansı Talebi (Zorunlu Detay: `softwareName`)
* `TECHNICAL_SUPPORT`: Teknik Destek Talebi (Zorunlu Detay: `description`)

### 🔄 Talep Statüleri (Request Statuses)
* `DRAFT`: Taslak talep.
* `IN_APPROVAL`: Onay süreci devam eden talep.
* `APPROVED`: Tüm onay adımları başarıyla tamamlanan talep.
* `REJECTED`: Herhangi bir adımda reddedilen talep.
* `CANCELLED`: İptal edilmiş talep.

### 🛡️ Onay Adımı Statüleri (Approval Step Statuses)
* `PENDING`: Bekleyen veya sırası gelen aktif adım.
* `APPROVED`: Onaylanmış adım.
* `REJECTED`: Reddedilmiş adım.
* `CANCELLED`: Reddedilme sebebiyle iptal edilen ardıl adımlar.

