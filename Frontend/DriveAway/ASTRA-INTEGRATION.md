# DriveAway frontend integration review

Reviewed 28 December 2026. Scope is Frontend/DriveAway. No service configuration, security, schema or branch changes.

## Baseline and design

GitHub HEAD, origin/main and local main pointed at 5e54550. The functional baseline includes the universal Angular integration 53682cd, the JWT dialog 63004ee, registration 2221c4f and billing 5e54550. The remote branches agence-service, api-gateway, facturation, front-universal-malek, gestion_vehicule_categorie, notification-service and user have tips in main’s history. The remaining comparisons with main showed these differences.

| Branch | Additional commits | Decision |
|---|---:|---|
| maintenance | 1 | Demo cleanup and workspace changes are outside this UI integration. |
| reservation-service | 5 | Bind the UI to main’s existing DTOs and endpoints. |
| polish-nouha | 3 | Do not import the wizard’s alternate contract lifecycle, AI licence evaluation or condition reports. These rely on different service code. |

The static prototype under Design/DriveAway simulates accounts, rental state, approvals and metrics in JavaScript. Its 26 distinct review screenshots cover the public site, customer journey, account, login and admin layouts across screen sizes. The second review directory contains duplicates. The supplied header screenshot identifies six destinations. Its white navigation bar is superseded by Astra’s charcoal palette. The Porsche campaign combines real photography and licensed video. Homepage cards show the catalogued Porsche Macan, BMW X5 and Mercedes-Benz Classe E. The Tunis-Carthage, La Marsa and Sousse cards use live active agencies and regional photographs. All active pickup options remain in the search form. The production app uses Angular Router URLs in place of prototype hash routes. The preview film, illustrated vehicle angles and invented branch photographs in the prototype are excluded. See [media credits](MEDIA.md).

## Contracts and coverage

The route table uses DrivePage for the public and client screens. The adminGuard protects /backoffice. Session initialization, refresh, logout, account creation and bearer attachment remain in auth/auth.ts. Relative /api/ requests use the existing Gateway. Token and logout requests use the existing /realms/driveaway proxy. Development uses proxy.conf.json and production uses the existing nginx.conf. Keep the original frontend origin for Stripe return and session storage.

| Customer entry | Gateway contract families | Coverage and limits |
|---|---|---|
| /utilisateurs | /api/users, /api/profils, /api/auth/register | Profile, licence, KYC, captcha, chatbot, client and admin forms. Account KPIs read the current user's invoices and ongoing reservations. Missing data displays a dash. |
| /vehicules | /api/vehicules, /api/categories, /api/media-forms | The seven priced models retain main's rates and filters. Availability is matched by make and model. The expandable live inventory retains individual plates and IDs. Unknown vehicles need a price from billing and appropriate uploaded media. Search, status filter and pagination operate on the admin fleet. |
| /reservations | /api/reservations, /api/factures/vehicules | Guest estimates, authenticated availability check, reservation, cancellation, contracts, OTP and PDF. Calendar offers come from /calendrier-prix for durations up to 30 days. Estimates count both dates, apply the 7- and 14-day discounts and exclude one-way fees. The server remains authoritative. Admin retains confirmation, contract creation, transfers and late contracts. |
| /facturation | /api/factures, /api/cautions, /api/paiements | Client and admin invoices, deposits, PDF, payment state, cash and Stripe checkout. No webhook logic in Angular. |
| /agences | /api/agences | Active agencies for the trip selector. Existing map, hours, points, proximity, tracking and admin tools remain in the agency module. |
| /maintenance | /api/maintenance/interventions, /api/maintenance/immobilisations | Customer guidance and contact link. Intervention, cost and immobilisation tools remain admin-only. |
| Header drawer | /api/notifications | Polling and mark-read actions remain scoped by the existing session and service contract. No simulated delivery. |

The new default admin dashboard uses annual revenue, pending reservations and current fleet state. The service status tab uses tab=services and still accepts tab=gateway bookmarks. The other operational tabs retain their named query parameters. Bootstrap 5.3 styles are selected in src/bootstrap.scss and ng-bootstrap 20 provides the fleet dropdown, pagination and success toasts. Angular native dialogs, form controls and the existing deferred modules remain in use.

## Comparison with main and verification

The final GitHub check matched local HEAD and origin/main at 5e54550b9951ab05549dd229db000ae9685d3359. The working tree showed 44 tracked changes and 34 untracked files under Frontend/DriveAway, including photographs, the film and the font licence. The tracked count includes two pre-existing edits to INTEGRATION.md and nginx.conf. Preserve these separately when staging. Documentation, Design and .vscode already had local changes outside this integration. Git reported no changes under Backend or Docker or in docker-compose.yml. No files were staged.

| Area | Change from main | What remains in place |
|---|---|---|
| Navigation | Dark header with all six destinations visible to guests on desktop and in the mobile menu, account sidebar and separate admin navigation. Admin logins open the dashboard and direct customer links map to admin tabs. | Guests can browse. Clients cannot open the admin workspace. Existing session, token, refresh, sign-out and payment return handling remain in use. |
| Forms | Angular validators cover 24 forms and 106 field bindings including filters. Invalid submits focus the first invalid field and show French feedback. Personal names accept Unicode letters, spaces, hyphens and apostrophes. Entered optional fields are checked too. | Native date and numeric inputs remain for keyboards and pickers. Angular handles validation. Checkbox toggles remain boolean. Uploads have separate file checks. |
| Trips | Pickup and return agencies survive the trip search. Rental estimates include the return day and length discounts. | Reservation dates follow the existing date-only contract. Billing retains its separate duration rules. No time-of-day booking or simulated availability was added. |
| Billing | Recording cash is restricted to the admin UI. Customers retain main's invoice, deposit, PDF and card-payment flows. | Server-side cash handling checks invoice ownership. The reviewed rules lack an explicit admin-only restriction for cash collection. The frontend cannot enforce this on the server. No cash payment was submitted. |
| Messaging | Visible technical labels and diagnostic errors were replaced with French service names and actionable messages. | All requests still use the existing interfaces. |

### Checks performed

- Production build passed with a 479.41 kB initial bundle. Bootstrap Sass emitted deprecation warnings. All 60 Angular tests in eight files passed.
- All 14 project containers were running. Sixteen read-only checks across the seven services and platform status returned the expected results. The client received 403 for maintenance records and billing statistics. The live Clio estimates for one, seven and fourteen days were 145, 964.25 and 1827 DT.
- Chrome exercised sign-in, role routing, invalid registration, vehicle and trip inputs, search, account screens and the eight admin tabs. The homepage was compared with the design at port 4317 and checked at widths of 320, 390, 820, 1051, 1080, 1265, 1440 and 1880 pixels. Browser checks blocked business-data writes.
- The test client has no linked customer profile. Its reservation screen correctly prompts for profile creation. Live signup, profile creation, booking, cancellation, contract signing, payment and email delivery still need a controlled end-to-end run.

## Review sequence

1. Run npm ci, npm run build and npm test -- --watch=false from this directory. The application builder has a 500 kB initial warning and 1 MB error budget. Bootstrap SCSS imports can emit deprecation warnings.
2. For local development run npm start -- --port 4300 with the existing services running. For integrated Stripe testing use the frontend on localhost:4200. Recreate the frontend from the updated source when rebuilding containers. A static preview copied to a running container lasts only until it is recreated.
3. Check the six links, mobile menu, reduced motion, pause, day mode, gallery, category links and filters. Search with an active agency and dates, then verify the car and agency survive sign-in.
4. Check the client account, notification drawer, reservation calendar, invoices and denied admin route. Verify the eight admin tabs, KPI values, fleet search, pagination, filters and empty states.
5. In a dedicated test session exercise signup, profile updates, booking, cancellation, signing, PDF, admin mutations, notifications and payment. Check the email recipient before paying. The existing SMTP configuration may send real email.

## Boundaries

The interface remains French. The prototype’s simulated English toggle, sample credentials, fictitious rates, simulated transitions and generated film are excluded. This integration preserves main’s available screens. Main also exposes APIs without complete customer journeys in its Angular app, including waiting lists, upgrade workflows and optional equipment stock. No new rules or service changes were introduced for these. The prototype's visual layout is adapted to the original forms, including the admin-only maintenance screen and the contract lifecycle.
