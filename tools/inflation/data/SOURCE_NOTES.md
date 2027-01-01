# Monthly inflation observations

[English](SOURCE_NOTES.md) · [简体中文](SOURCE_NOTES.zh-CN.md)

Checked on 17 December 2026. The file contains 8,577 monthly year-on-year percentages for the ten currency areas in Sumbrim. The 15th identifies the reference month. Publication dates vary by agency. Releases for October can be the latest available in December.

[The source catalog](sources.json) is used by both the importer and the bilingual in-app guide. It gives the publisher, the specific series, the precise bounds of every segment and the public link. [The download manifest](raw/downloads.json) records the URLs and SHA-256 of the source responses before extracting the relevant columns. Bulk endpoints can change when a new release is published. The compact archive in [`observations.csv`](raw/observations.csv) freezes the input values used here.

| Area | Coverage | Inputs and limitations |
| --- | --- | --- |
| USD | 1914-01 through 2026-11 | Unadjusted BLS CPI-U from FRED, starting in January 1913. [BLS explains](https://www.bls.gov/news.release/archives/cpi_11102026.htm) why October 2025 is absent and October 2026 lacks a year-ago denominator. Both are gaps. |
| CAD | 1915-01 through 2026-11 | Statistics Canada all-items index for Canada, unadjusted, vector 41690973 from January 1914. |
| GBP | 1916-01 through 2026-11 | BIS linked series through 1988, including the Bank of England historical reconstruction. ONS D7G7 from January 1989. |
| CHF | 1922-01 through 2026-11 | BIS through November 1983, then Swiss FSO total CPI, annual change sheet. |
| JPY | 1947-08 through 2026-10 | Statistics Bureau of Japan monthly national annual rates on e-Stat. Series 0163 excludes imputed housing rent through December 1970. All-items 0001 from January 1971. |
| SGD | 1962-01 through 2026-10 | Singapore Department of Statistics, all-items CPI for all households, table M213781. |
| HKD | 1965-09 through 2026-10 | Linked CPI via BIS through September 1981, including a middle-income household basket in July 1974 through June 1980. Earlier retail-price data excluded. C&SD composite CPI table 510-60001 from October 1981 and the October 2026 [release](https://www.info.gov.hk/gia/general/202611/20/P2026112000312.htm). |
| CNY | 1996-01 through 2026-11 | BIS national CPI history through 2007 includes BIS index calculations before 2001. National year-on-year series via Eastmoney from January 2008, cross-checked against NBS releases, with November 2026 from NBS directly. |
| EUR | 1997-01 through 2026-11 | Eurostat changing-composition euro area all-items HICP, annual change. Earlier estimated series excluded. |
| AUD | 2018-09 through 2026-10 | ABS Monthly CPI Indicator through March 2025, with partial monthly collection. Complete monthly CPI annual changes from April 2025. No quarterly interpolation. |

## Calculation and review

For the US and Canada, [`build_dataset.py`](build_dataset.py) calculates the percentage change as `(current index − year-ago index) × 100 / year-ago index`. The denominator is the index for the same calendar month one year earlier. A missing comparison month leaves a gap. A zero or negative index stops the build. Round to one decimal place with `ROUND_HALF_UP` and store zero as `0.00`.

The other series use published year-on-year rates and the historical [BIS coverage and linking conventions](https://www.bis.org/statistics/cp/cp_long_documentation.pdf). The monthly BIS series for GB, CH, CN and HK use unit `771` and one decimal place. The national Chinese series uses the national headline rate rounded to one decimal. Historical basket and methodology changes limit comparisons across the indicated boundaries.

Trading Economics aggregates national releases. Its original public ten-year chart capture remains in [`visible-chart-evidence.json`](raw/visible-chart-evidence.json) for comparison. It covers 1,096 months. The agency data differ for one US month, four euro area months and three Hong Kong months. [Coverage and exact revisions](coverage.json) give old and new values. Statistical revisions and changes of index base can affect past releases. The World Bank is not an input to this series.

Before import, run the [offline checks](../README.md#offline-checks). The builder checks dates, overlap, gaps and coverage, then writes [monthly observations](inflation_monthly_raw.csv), [intervals](inflation_change_points.csv) and the [coverage report](coverage.json). The monthly file is authoritative for provenance. One interval can span a source change if the rate stays equal. Grouping preserves the first and last observed months and breaks on gaps. Reconcile any administrative corrections against the import plan before applying a later release. This describes the initial import. See [daily verification](../README.md#daily-verification) for later releases.
