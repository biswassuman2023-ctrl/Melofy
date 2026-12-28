# Melofy accounts: setting them up

Melofy is built without accounts until these steps are done. Nothing here costs money on Supabase's
Free plan and Google's sign-in is free. Do it once, in this order. How it works is in `CLAUDE.md` §7.21.

**Never** put a secret key (`sb_secret_…` or `service_role`), the Google client secret or your database
password in the app, in `local.properties`, in this folder or in a chat. The build refuses a secret Supabase key.

## 1. Supabase project

1. Sign in at https://supabase.com/dashboard and press **New project**.
2. Name it `Melofy`, let it make a strong database password (keep it in your password manager), choose the
   region nearest to you and the **Free** plan.
3. When it is ready, open **Project Settings → API Keys** and note two things that aren't secret:
   - the **Project URL**, `https://<ref>.supabase.co`
   - the **Publishable key**, `sb_publishable_…`

## 2. Google

In https://console.cloud.google.com make a project called `Melofy`, then open **Google Auth Platform**.

1. **Branding:** app name `Melofy`, your support address and contact address.
2. **Audience:** `External`. While its status is *Testing*, only the test users you add there can sign in,
   so add your own test accounts. Publishing it later needs a privacy policy page.
3. **Data access:** only `openid`, `userinfo.email` and `userinfo.profile`.
4. **Clients → Create client → Web application**, named `Melofy server`.
   Authorised redirect URI: `https://<ref>.supabase.co/auth/v1/callback`
   (Melofy doesn't use the redirect itself: Google's sheet answers in the app. Supabase's own page expects it.)
   Note its **Client ID** (not secret) and its **Client secret** (secret).
5. **Clients → Create client → Android**, named `Melofy debug`.
   - Package name: `com.melofy.app` (`com.opentune.app` until 2026-12-28: that client only serves old test versions)
   - SHA-1: `1B:42:9C:63:BA:A2:19:9C:C4:41:89:4F:C0:93:A7:AC:A0:FC:24:AB`

   That is this computer's debug key, which signs every test APK so far. A release key, another computer
   or Google Play's own signing each need one more Android client with their own SHA-1.

## 3. Google in Supabase

**Authentication → Sign In / Providers → Google:** switch it on.

- **Client IDs:** the *web* client ID first, then a comma and the *Android* client ID.
- **Client Secret:** the web client's secret. This is the only place it goes.
- Leave **Skip nonce checks** off.

In the same place switch **Email** off, so that Google is the only way in.

## 4. The table and the deletion function

In PowerShell, in the project folder. `<ref>` is the part before `.supabase.co`. The first command opens
the browser to sign you in; the second asks for the database password.

```powershell
npx supabase login
npx supabase link --project-ref <ref>
npx supabase db push --remote
npx supabase functions deploy delete-account
```

The function needs no secret from you: Supabase gives it its own.

Then open **SQL Editor**, paste all of `supabase/tests/isolation.sql` and run it. It must say
`Accounts are isolated`. Do the same with `supabase/tests/library_isolation.sql`, which must say
`Libraries are isolated`. Both undo everything they do.

## 5. The app

Add three lines to `local.properties` (it is never committed), then build again:

```properties
melofy.supabaseUrl=https://<ref>.supabase.co
melofy.supabasePublishableKey=sb_publishable_...
melofy.googleWebClientId=<number>-<letters>.apps.googleusercontent.com
```

`googleWebClientId` is the **web** client's ID, not the Android one.

## The release key

Once the production signing key exists (`docs/release/RELEASING.md`):

1. Read its fingerprint: `keytool -list -v -keystore <path to the key>`. Google's Android client takes the **SHA-1**;
   keep the SHA-256 for the release page and for Android's developer verification.
2. **Clients → Create client → Android**, named `Melofy release`: `com.melofy.app` and that SHA-1. Keep the debug one.
3. In Supabase, add the new Android client ID after the others under **Client IDs**. The web client stays first and
   unchanged, so `melofy.googleWebClientId` and existing accounts stay the same.
4. **Branding:** the website, its `/privacy` and `/terms`, and its domain under **Authorised domains**. The domain must
   be verified as yours in Google Search Console.
5. **Audience → Publish app.** Melofy only asks for `openid`, `email` and `profile`, which aren't sensitive scopes.
   Until Google has verified the brand, its sheet may show a domain in place of Melofy's name.
6. Sign in with the signed release on a real phone, with a Google account that was never a test user.

## If signing in fails

| What you see | Most likely |
|---|---|
| Google's sheet closes at once and nothing happens | The Android client's package name or SHA-1 is wrong, or the account isn't a test user |
| "Melofy's server didn't accept this sign-in" | The web client ID isn't first under Client IDs in Supabase, or Google is switched off there |
| "Melofy's server isn't answering properly" | A wrong URL or key, or the project is paused (Free projects pause after a week without use; press Restore) |
| "Your account wasn't deleted" | `delete-account` isn't deployed. Its log is under Edge Functions |
