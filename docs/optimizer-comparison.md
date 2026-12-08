# CP-SAT Optimizer vs Greedy Planner Benchmark

- **Catalog / Data Basis**: Phase 4 test fixture catalog (`src/test/resources/fixtures/phase4/`: 18 published + 1 incomplete allergen-excluded recipe, verified manual prices)
- **Scenarios Evaluated**: 21 (20 household/dietary scenarios + 7d/14d/31d window stress runs)

## Summary

- Both feasible cases: 16
- Cases where ONLY CP-SAT found a feasible plan (Greedy infeasible): 3
- True infeasible cases under both planners: 2
- Consumption cost (both feasible): CP-SAT strictly lower = 15, ties = 0, Greedy strictly lower = 1
- Shopping purchase cost (both feasible): CP-SAT strictly lower = 13, ties = 0, Greedy strictly lower = 3

## Scenario Measurements

| Scenario | Days | Greedy / Opt | Cons Cost Rs (G/O) | Purchase Cost Rs (G/O) | Pref (G/O) | Distinct Recipes (G/O) | Fresh Items (G/O) | Fresh Waste g (G/O) | Runtime ms (G/O) | Solver Status |
|---|---:|---|---|---|---|---|---|---|---|---|
| 01-single-student | 7 | FEASIBLE / FEASIBLE | 866.23 / 837.12 | 1698.00 / 1598.00 | 4933 / 4911 | 11 / 13 | 6 / 6 | 2980 / 1300 | 37 / 5030 | FEASIBLE |
| 02-couple | 7 | FEASIBLE / FEASIBLE | 1689.59 / 1604.13 | 2463.00 / 2268.00 | 4933 / 4890 | 11 / 13 | 6 / 6 | 2960 / 1500 | 10 / 5027 | FEASIBLE |
| 03-family-4 | 7 | FEASIBLE / FEASIBLE | 2906.61 / 2765.09 | 3645.00 / 3325.00 | 4933 / 4903 | 11 / 13 | 6 / 6 | 2930 / 1630 | 6 / 5023 | FEASIBLE |
| 04-senior-mild | 7 | FEASIBLE / FEASIBLE | 2189.34 / 1575.93 | 3010.00 / 2328.00 | 5072 / 5044 | 12 / 12 | 8 / 5 | 2479 / 1565 | 6 / 1074 | OPTIMAL |
| 05-vegan | 7 | FEASIBLE / FEASIBLE | 804.21 / 784.98 | 1603.00 / 1553.00 | 4417 / 4407 | 10 / 13 | 4 / 5 | 2380 / 1450 | 10 / 5017 | FEASIBLE |
| 06-eggetarian | 7 | FEASIBLE / FEASIBLE | 855.01 / 837.99 | 1699.00 / 1647.00 | 4961 / 4946 | 12 / 15 | 7 / 8 | 2240 / 2100 | 10 / 5013 | FEASIBLE |
| 07-jain-strict | 7 | INFEASIBLE / FEASIBLE | - / 822.92 | - / 1573.00 | 0 / 4514 | 0 / 10 | 0 / 3 | 0 / 1220 | 4 / 62 | OPTIMAL |
| 08-jain-no-root | 7 | INFEASIBLE / FEASIBLE | - / 870.33 | - / 1683.00 | 0 / 5044 | 0 / 12 | 0 / 5 | 0 / 1900 | 2 / 92 | OPTIMAL |
| 09-jain-no-onion-garlic | 7 | FEASIBLE / FEASIBLE | 847.20 / 837.12 | 1638.00 / 1598.00 | 4921 / 4911 | 11 / 13 | 5 / 6 | 2220 / 1300 | 11 / 531 | OPTIMAL |
| 10-peanut-allergy | 7 | FEASIBLE / FEASIBLE | 866.23 / 837.12 | 1698.00 / 1598.00 | 4933 / 4911 | 11 / 13 | 6 / 6 | 2980 / 1300 | 5 / 5026 | FEASIBLE |
| 11-dairy-intolerance | 7 | FEASIBLE / FEASIBLE | 804.21 / 784.98 | 1603.00 / 1553.00 | 4417 / 4407 | 10 / 13 | 4 / 5 | 2380 / 1450 | 3 / 5013 | FEASIBLE |
| 12-mixed-jain-nonveg | 5 | FEASIBLE / FEASIBLE | 1226.31 / 1121.14 | 1698.00 / 1760.00 | 2698 / 2695 | 9 / 10 | 3 / 3 | 560 / 560 | 8 / 63 | OPTIMAL |
| 13-tight-budget | 7 | INFEASIBLE / INFEASIBLE | - / - | - / - | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 13 / 29 | INFEASIBLE |
| 14-tiny-pool | 7 | INFEASIBLE / INFEASIBLE | - / - | - / - | 0 / 0 | 0 / 0 | 0 / 0 | 0 / 0 | 2 / 15 | INFEASIBLE |
| 15-1day | 1 | FEASIBLE / FEASIBLE | 119.49 / 110.23 | 830.00 / 1093.00 | 736 / 733 | 6 / 8 | 4 / 4 | 2300 / 2290 | 2 / 20 | OPTIMAL |
| 16-14day | 14 | INFEASIBLE / FEASIBLE | - / 1636.65 | - / 2383.00 | 0 / 9392 | 0 / 13 | 0 / 6 | 0 / 1020 | 2 / 5022 | FEASIBLE |
| 17-31day | 31 | FEASIBLE / FEASIBLE | 3941.48 / 3748.00 | 4476.00 / 4371.00 | 22696 / 22577 | 10 / 13 | 6 / 6 | 2450 / 2660 | 5 / 5030 | FEASIBLE |
| 18-cross-month | 7 | FEASIBLE / FEASIBLE | 866.23 / 837.12 | 1698.00 / 1598.00 | 4933 / 4911 | 11 / 13 | 6 / 6 | 2980 / 1300 | 2 / 5020 | FEASIBLE |
| 19-limited-equipment | 4 | FEASIBLE / FEASIBLE | 416.87 / 411.50 | 1130.00 / 1082.00 | 1772 / 1764 | 10 / 10 | 8 / 8 | 2740 / 2640 | 1 / 22 | OPTIMAL |
| 20-dislike-and-pantry | 7 | FEASIBLE / FEASIBLE | 839.54 / 841.80 | 1608.00 / 1678.00 | 4789 / 4767 | 11 / 14 | 5 / 6 | 1450 / 1340 | 3 / 5012 | FEASIBLE |
| 21-tight-rs5000-student-7d | 7 | FEASIBLE / FEASIBLE | 866.23 / 847.01 | 1698.00 / 1648.00 | 4933 / 4923 | 11 / 14 | 6 / 7 | 2980 / 2050 | 2 / 5022 | FEASIBLE |
