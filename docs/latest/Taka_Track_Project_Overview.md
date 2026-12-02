

**East West University**

**Taka Track**

Automatic Expense Tracking from Financial SMS and Receipt Scanning

| Course Code | CSE495 |
| :---- | :---- |
| **Course Name** | IT Project Management and Entrepreneurship |
| **Section** | 05 |
| **Semester** | Fall2026 |
| **Instructor** | Proma Chowdhury |
| **Department** | Computer Science and Engineering |
| **Submission Date** | 7th October, 2026 |

**Group 3**

| \# | Member Name | Student ID |
| :---: | ----- | :---: |
| 1 | Saad Ibne Islam  | 2023-3-60-247 |
| 2 | Md Yasir Arafat Khan | 2023-3-60-079 |
| 3 | Md. Ashik-Uz-Zaman | 2023-3-60-074 |
| 4 | Ardun Nur Oyshi | 2023-3-60-444 |
| 5 | Khalid mahmud Arifin | 2023-2-60-260 |

**Table of Contents:**

[1\. Project Overview	3](#heading=)

[2\. Problem Statement	3](#heading=)

[3\. Business Value & Unique Selling Points	4](#heading=)

[4\. Main Modules	4](#heading=)

[4.1 SMS Transaction Capture	4](#heading=)

[4.2 Receipt Scanner (OCR)	5](#heading=)

[4.3 Smart Categorization & Budgeting	5](#heading=)

[4.4 Insights, Reports & Web Dashboard	5](#heading=)

[4.5 Accounts & Shared Expenses	5](#heading=)

[5\. System Architecture	6](#heading=)

[6\. Key Stakeholders	7](#heading=)

# **1\. Project Overview**

Taka Track is **an Android app with a web dashboard** that automatically tracks **income and expenses**. Whenever a user receives a transaction **SMS** from mobile wallets like bKash and Nagad, a bank, or a utility provider, the app logs the transaction under the right category without any typing.

For purchases without ***an SMS, users can scan a paper receipt or upload an order screenshot***. The app’s OCR reads the merchant name, date, and total paid. Any cash spent can be entered in a few taps. Everything stays organized in one place, checked against monthly budgets and summarized in reports. Accounts are optional, needed only for cloud sync, the web dashboard, and splitting costs with friends or family.

| At a Glance |  |
| :---- | :---- |
| **Platform** | Android app \+ web dashboard |
| **Data sources** | Financial SMS, scanned receipts (OCR), and quick manual entry |
| **Supported SMS** | bKash, Nagad, Rocket, Upay, bank card alerts, telco top-ups, and utility bill notices |
| **Target users** | Students, young professionals, families, small shop owners, and freelancers in Bangladesh |
| **Account** | Optional for basic offline use; required for cloud sync, web dashboard, and shared splits |
| **Cost to users** | Free |

# **2\. Problem Statement**

Most people lose track of where their money goes each month. Existing budgeting tools fail to address this for Bangladeshi users:

* **Manual entry fails.** Typing in every single transaction by hand gets exhausting, and most people stop after a few days.  
* **Money is split everywhere.** Balances sit across bKash, Nagad, bank cards, and pocket cash. Each app only shows its own records, leaving no combined view.  
* **Foreign apps ignore Bangladesh.** Global budgeting apps rely on bank integrations that local mobile financial services and banks simply do not support.  
* **Receipts get lost.** Paper slips from supermarkets, cafes, and utility bills fade or get tossed out before anyone records them.

As a result, overspending, forgotten subscriptions, and missed savings goals only surface at month’s end, when it is too late to fix.

| Problem | How Taka Track Solves It |
| :---- | :---- |
| Logging expenses by hand gets tiring | Transactions are captured automatically from SMS notifications |
| Balances scattered across multiple apps | Combines mobile wallets, cards, receipts, and cash on one screen |
| Global apps do not support local banks | Custom regex parsers for bKash, Nagad, Rocket, Upay, and local banks |
| Paper receipts fade or end up thrown away | Camera OCR extracts store name, date, and total, saving the receipt photo |

# **3\. Business Value & Unique Selling Points**

| 1\. Built for Local Mobile Money Reads transaction SMS from bKash, Nagad, Rocket, Upay, local banks, and utilities, which foreign finance apps completely ignore. | 2\. SMS and Receipt Scanning in One App Captures digital payments from SMS and cash retail purchases from receipts, tracking daily expenses with minimal typing. |
| :---- | :---- |
| **3\. Privacy-First by Design** Only reads financial SMS from recognized senders, ignoring private chats and OTPs. Core features work offline without an account. | **4\. Free for Everyone** All core features are free, keeping the app accessible to students, families, and freelancers on tight budgets. |

**Value delivered to users**

* **Time saved:** no manual logging required for digital transactions.  
* **Unified snapshot:** a clear view of total income, spending, and balances across accounts.  
* **Better control:** alerts trigger before budget limits get crossed or recurring bills arrive.  
* **Fair cost-sharing:** keeps shared expenses transparent so group balances settle smoothly.

# 

# **4\. Main Modules**

Taka Track is organized into five modules:

| \# | Module | Main Responsibility |
| ----- | :---- | :---- |
| **1** | **SMS Transaction Capture** | Converts incoming financial SMS into structured ledger entries |
| **2** | **Receipt Scanner (OCR)** | Extracts store name, transaction date, and total from receipt photos |
| **3** | **Smart Categorization & Budgeting** | Assigns categories, tracks budget limits, alerts on bills, and logs savings |
| **4** | **Insights, Reports & Web Dashboard** | Displays spending trends, exports monthly reports, and offers desktop access |
| **5** | **Accounts & Shared Expenses** | Manages optional sync, cash records, and group expense splits |

## **4.1 SMS Transaction Capture**

*Converts incoming financial SMS messages directly into organized transactions.*

* **Supported senders:** bKash, Nagad, Rocket, Upay, bank card alerts, mobile top-ups, and utility bill receipts (such as DESCO and Titas).  
* **Rule-based parsing:** dedicated regex templates extract amount, transaction type (send money, cash-out, payment, received, top-up, bill pay), merchant or recipient, fee, balance, and TxnID.  
* **Real-time & history import:** processes incoming SMS in real time, with an optional one-time scan of past inbox messages during setup.  
* **Income detection:** records received money and salary credits as income rather than spending.  
* **Filtering:** strictly ignores personal messages, promotional spam, and OTP codes.

## **4.2 Receipt Scanner (OCR)**

*Logs purchases that do not produce an SMS by reading printed or digital receipts.*

* **Input:** capture photos with the camera or upload screenshots from the gallery.  
* **Supported receipts:** printed supermarket slips (Shwapno, Agora, Unimart), restaurant bills, paper utility receipts, and order screenshots (Foodpanda, Pathao, Daraz).  
* **Scope:** reads typed English text; handwritten notes and receipts are not supported.  
* **AI-based extraction:** identifies store name, date, and total paid, letting the user confirm before saving the photo with the record.  
* **Duplicates:** receipt entries stay separate from SMS logs, with an easy manual merge option if a purchase shows up in both.  
* **Future scope:** extracting individual line items from itemized grocery receipts.

## **4.3 Smart Categorization & Budgeting**

*Organizes every transaction and keeps spending within target limits.*

* **Auto categorization:** sorts expenses into Food, Transport, Utilities, Shopping, Mobile Recharge, Health, and Education, remembering user corrections.  
* **Budgets & alerts:** monthly and category-specific budget limits with alerts when spending nears or crosses the threshold.  
* **Recurring payments:** flags repeating bills (broadband, streaming, utility plans) and reminds users before the next charge.  
* **Savings goals:** lets users set savings targets and track progress over time.

## **4.4 Insights, Reports & Web Dashboard**

*Turns raw transaction data into clear, practical summaries.*

* **Dashboard:** displays income versus expenses, monthly balance, and top spending categories.  
* **Charts & reports:** category breakdowns, daily trends, and downloadable monthly summary reports.  
* **Export:** saves transaction histories and monthly summaries as PDF or Excel files.  
* **Web dashboard:** desktop browser view for reviewing transactions, budgets, and reports on a monitor.

## **4.5 Accounts & Shared Expenses**

*Manages user accounts, cloud backup, cash entries, and group expense splits.*

* **Offline-first:** works completely without an account; signing up is needed only for sync, the web dashboard, and shared groups.  
* **Account & sync:** optional login enables cross-device sync and automated cloud backups.  
* **Manual entry:** a quick two-tap screen for unrecorded cash expenses and side income.  
* **Shared expense groups:** members add shared costs to a group ledger (similar to Splitwise), showing who paid and calculating net balances.

# 

# 

# 

# 

# **5\. System Architecture**

The system uses a layered architecture: data enters from three sources, passes through parsing and categorization pipelines, stores in a local database (with optional cloud sync), and surfaces via the Android app and web dashboard.

| INPUT SOURCES |  |  |
| :---: | :---: | :---: |
| **Financial SMS** MFS, bank cards, telco, utility bills | **Receipts** Camera snapshots and app screenshots | **Manual Entry** Cash spending and informal income |

▼

| PROCESSING |  |  |
| :---: | :---: | :---: |
| **SMS Parser** Template-based regex extraction | **Receipt OCR** Optical character recognition | **Categorization & Budget Engine** Category assignment, limits, and recurring bill checks |

▼

| DATA |  |
| :---: | :---: |
| **Local Database** On-device SQLite / Room, works offline | **Cloud Sync & Accounts** Optional backend for sync, backup, and groups |

▼

| PRESENTATION |  |  |  |
| :---: | :---: | :---: | :---: |
| **Android App** Primary mobile interface | **Web Dashboard** Desktop dashboard for larger screens | **Shared Groups** Shared group ledgers and balances | **Reports & Export** Downloadable PDF and Excel spreadsheets |

*Figure 1: Taka Track layered system architecture*

**How a transaction flows**

1. 1\. A financial SMS arrives, a receipt is photographed, or the user enters cash spent.  
2. 2\. The SMS Parser or Receipt OCR pulls the date, merchant, and transaction amounts.  
3. 3\. The Categorization Engine tags the entry, checks budget limits, and checks for recurring bills.  
4. 4\. The entry writes to the local SQLite database and syncs to the cloud if logged in.  
5. 5\. The transaction updates immediately across the mobile app, web dashboard, reports, and any shared group.

*Note: The team will finalize during technical design whether OCR runs on-device (via ML Kit) or offloads to a cloud API.*

# 

# **6\. Key Stakeholders**

Primary stakeholders build or use the app directly, while indirect stakeholders govern external message formats and technical services.

| Stakeholder | Type | Role |
| ----- | :---: | ----- |
| **End users** | **Primary** | People tracking personal finances who want automatic, private, and dependable logging. |
| **Family / shared-group members** | **Primary** | Members of shared ledgers who need transparent cost-sharing and simple balance settlement. |
| **Development team** | **Primary** | Student team responsible for designing, building, testing, and supporting the application. |
| **MFS providers & banks** | **Indirect** | bKash, Nagad, Rocket, Upay, and banks whose SMS alert formats require parser updates when modified. |
| **OCR / AI service providers** | **Indirect** | Third-party vision libraries or cloud APIs providing character recognition if cloud OCR is chosen. |
| **Merchants & shops** | **Indirect** | Shops and delivery apps issuing receipts, where print clarity and layout affect OCR success. |

