# PKAI — PROJEK KYBORD AI (paket lengkap)

Paket ini menggabungkan source Android PKAI, workflow pembuat APK otomatis, dan backend Cloudflare Workers AI untuk Vercel. Handler backend lokal juga menyediakan `default export` agar tidak gagal jika sistem deployment memuat modul server tersebut. Aplikasi Android memakai endpoint `/api/ask`; backend mengembalikan nama provider dan model pada setiap jawaban.

## Isi ZIP
- `app/`: source aplikasi Android dan keyboard.
- `.github/workflows/build-apk.yml`: build APK otomatis di GitHub Actions.
- `api/`: Vercel Functions untuk `/`, `/health`, dan `/api/ask`.
- `backend/cloudflare.js`: integrasi REST API Cloudflare Workers AI.
- `backend/server.js`: server lokal untuk pengujian.
- `vercel.json`: pemetaan route Vercel.

## 1. Deploy backend ke Vercel
1. Upload isi folder proyek ini ke root repository GitHub (jangan upload ZIP sebagai file tunggal).
2. Import repository itu ke Vercel. Pastikan **Root Directory adalah `.` (root repository)**, bukan `backend`. Ini penting agar Vercel memakai folder `api/` dan tidak salah memuat `backend/server.js` sebagai entrypoint.
3. Di Vercel → Project → Settings → Environment Variables, tambahkan: `CLOUDFLARE_ACCOUNT_ID`, `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_MODEL`, dan `PKAI_TOKEN`.
4. `CLOUDFLARE_MODEL` default: `@cf/deepseek-ai/deepseek-v4.1-flash-1017`.
5. Isi `PKAI_TOKEN` dengan rahasia panjang buatan sendiri. Nilai yang sama harus dimasukkan ke menu Pengaturan di APK PKAI.
6. Pilih Production (dan Preview jika perlu), Save, lalu Redeploy.

Jangan pernah memasukkan Cloudflare API Token ke APK, source Android, atau repository GitHub.

## 2. Domain backend
Source Android menggunakan default `https://ai-brcy.vercel.app`. Jika domain Vercel proyek berbeda, ubah URL di PKAI → Pengaturan. Base URL tidak perlu diakhiri `/health` atau `/api/ask`.

Tes: buka `https://DOMAIN-KAMU/` untuk melihat `provider` dan `model`. Hasil yang benar menyebut `Cloudflare Workers AI`, bukan OpenAI. `/health` memerlukan `X-PKAI-Token` jika `PKAI_TOKEN` diaktifkan.

## 3. Build APK
GitHub Actions akan membangun APK secara otomatis saat commit ke `main` atau melalui Actions → Build APK PKAI → Run workflow. Setelah selesai, buka workflow run → Artifacts → `PKAI-APK` untuk mengunduh `PKAI-v1.0.apk`.

**Catatan:** ZIP ini berisi source Android dan workflow build, bukan APK hasil kompilasi. APK perlu dihasilkan oleh GitHub Actions. Build lokal tidak disertakan karena membutuhkan Android SDK dan distribusi Gradle.

## 4. Pasang dan hubungkan APK
1. Install APK hasil GitHub Actions.
2. Buka PKAI dan masukkan PIN `2026`.
3. Masuk Pengaturan. Base URL: `https://ai-brcy.vercel.app` (atau domain proyek kamu).
4. Isi Token Aplikasi dengan nilai `PKAI_TOKEN` yang sama persis seperti di Vercel.
5. Simpan, lalu buka Status AI untuk mengecek backend.
6. Aktifkan keyboard PKAI melalui pengaturan Keyboard Android.

## 5. Pengujian lokal backend
Memerlukan Node.js 22 atau lebih baru.
```bash
cd backend
cp .env.example .env
# isi nilai Cloudflare dan PKAI_TOKEN di .env
npm test
npm start
```

## Catatan kuota
Cloudflare Workers AI memiliki batas penggunaan sesuai akun dan model. Paket ini tidak menghilangkan batas kuota.
