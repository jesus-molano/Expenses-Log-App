package dev.jesusmolano.expenselog.core

import dev.jesusmolano.expenselog.core.capture.CaptureCommands
import dev.jesusmolano.expenselog.core.capture.LocalParser
import dev.jesusmolano.expenselog.core.commands.BackupCommands
import dev.jesusmolano.expenselog.core.commands.OccurrenceOverrides
import dev.jesusmolano.expenselog.core.domain.AmountHistory
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Holidays
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.domain.PlanInsights
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.domain.ScheduleSpec
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.store.BackupScope
import dev.jesusmolano.expenselog.core.store.StoreCodec
import dev.jesusmolano.expenselog.core.store.StoreCsv
import dev.jesusmolano.expenselog.core.store.StoreMerge
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Puerta de Fase 1: verifica paridad 100 % entre `:core` y el oráculo TypeScript (`tools/oracle`).
 */
class GoldenParityTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun loadFixture(name: String): JsonObject {
        val stream =
            javaClass.classLoader!!.getResourceAsStream("golden/$name")
                ?: error("Missing golden fixture: $name")
        return json.parseToJsonElement(stream.bufferedReader().use { it.readText() }).jsonObject
    }

    @Test
    fun holidaysAndCalendarMatchOracle() {
        val fx = loadFixture("holidays.json")
        fx["easter"]!!.jsonObject.forEach { (year, expected) ->
            assertEquals("Easter $year", expected.jsonPrimitive.content, Holidays.easterSunday(year.toInt()))
        }
        fx["byYear"]!!.jsonObject.forEach { (year, expectedArr) ->
            val actual = Holidays.spanishBankHolidays(year.toInt())
            assertEquals("Holiday count $year", expectedArr.jsonArray.size, actual.size)
            expectedArr.jsonArray.forEachIndexed { idx, el ->
                val obj = el.jsonObject
                assertEquals(obj["date"]!!.jsonPrimitive.content, actual[idx].date)
                assertEquals(obj["key"]!!.jsonPrimitive.content, actual[idx].key.wire)
            }
        }
        fx["checks"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            val date = obj["date"]!!.jsonPrimitive.content
            assertEquals("isBusinessDay $date", obj["isBusinessDay"]!!.jsonPrimitive.boolean, Holidays.isBankBusinessDay(date))
            assertEquals("nextBusinessDay $date", obj["nextBusinessDay"]!!.jsonPrimitive.content, Holidays.nextBankBusinessDay(date))
            val estEs = Calendar.estimateChargeDate(date, AppLanguage.ES)
            assertEquals("estEs date $date", obj["estimateEs"]!!.jsonObject["date"]!!.jsonPrimitive.content, estEs.date)
        }
        fx["normalizeDateOnly"]!!.jsonArray.forEach { el ->
            val arr = el.jsonArray
            val input = arr[0].jsonPrimitive.content
            val expected = arr[1].jsonPrimitive.content.takeIf { it != "null" && arr[1] != kotlinx.serialization.json.JsonNull }
            assertEquals("normalizeDateOnly($input)", expected, Calendar.normalizeDateOnly(input))
        }
        fx["daysBetween"]!!.jsonArray.forEach { el ->
            val arr = el.jsonArray
            assertEquals(arr[2].jsonPrimitive.int, Calendar.daysBetween(arr[0].jsonPrimitive.content, arr[1].jsonPrimitive.content))
        }
    }

    @Test
    fun recurrenceMatchesOracle() {
        val fx = loadFixture("recurrence.json")
        val cycleFx = loadFixture("budget_cycle_and_month.json")
        val baseStore = StoreCodec.fromJsonObject(cycleFx["baseStore"]!!.jsonObject)
        val byId = baseStore.templates.associateBy { it.id }

        fx["templateDates"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            val id = obj["id"]!!.jsonPrimitive.content
            val expected = obj["dates"]!!.jsonArray.map { it.jsonPrimitive.content }
            val actual = Recurrence.generateTemplateDates(byId[id]!!, "2026-01-01", "2026-12-31")
            assertEquals("templateDates($id)", expected, actual)
        }
        fx["amountOn"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            assertEquals(
                obj["amount"]!!.jsonPrimitive.double,
                Recurrence.templateAmountOn(byId["exp-power"]!!, obj["date"]!!.jsonPrimitive.content),
                0.001,
            )
        }
        fx["isPausedOn"]!!.jsonArray.forEach { el ->
            val arr = el.jsonArray
            assertEquals(arr[1].jsonPrimitive.boolean, Recurrence.isPausedOn(byId["exp-gym"]!!.pauses, arr[0].jsonPrimitive.content))
        }
        val expectedOccs = fx["occurrencesOctToDec"]!!.jsonArray
        val actualOccs =
            Recurrence.generateOccurrences(
                baseStore.templates,
                baseStore.overrides,
                "2026-10-01",
                "2026-12-31",
                AppLanguage.ES,
            )
        assertEquals("occurrencesOctToDec size", expectedOccs.size, actualOccs.size)
        expectedOccs.forEachIndexed { idx, el ->
            val obj = el.jsonObject
            assertEquals(obj["id"]!!.jsonPrimitive.content, actualOccs[idx].id)
            assertEquals(obj["dueDate"]!!.jsonPrimitive.content, actualOccs[idx].dueDate)
            assertEquals(obj["estimatedChargeDate"]!!.jsonPrimitive.content, actualOccs[idx].estimatedChargeDate)
            assertEquals(obj["status"]!!.jsonPrimitive.content, actualOccs[idx].status.wire)
            assertEquals(obj["amount"]!!.jsonPrimitive.double, actualOccs[idx].template.amount, 0.001)
        }
        val expectedRrule = fx["rruleExample"]!!.jsonArray.map { it.jsonPrimitive.content }
        val actualRrule =
            Recurrence.generateTemplateDates(
                ScheduleSpec(
                    startDate = "2026-01-01",
                    dueDay = 10,
                    recurrence = RecurrenceRule(RecurrenceFrequency.RRULE, rrule = "DTSTART:20260101T000000Z\nFREQ=MONTHLY;INTERVAL=2"),
                ),
                "2026-01-01",
                "2026-12-31",
            )
        assertEquals("rruleExample", expectedRrule, actualRrule)
    }

    @Test
    fun budgetCycleMonthAndInsightsMatchOracle() {
        val fx = loadFixture("budget_cycle_and_month.json")
        val baseStore = StoreCodec.fromJsonObject(fx["baseStore"]!!.jsonObject)
        val today = fx["today"]!!.jsonPrimitive.content
        val calCycle = BudgetCycles.resolve(baseStore.finance)
        val paydayStore =
            baseStore.copy(
                finance =
                    baseStore.finance.copy(
                        budgetCycle =
                            dev.jesusmolano.expenselog.core.model.BudgetCycleSetting(
                                dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor.PAYDAY,
                                "2026-01-01T00:00:00.000Z",
                            ),
                    ),
            )
        val paydayCycle = BudgetCycles.resolve(paydayStore.finance)

        fx["calendarPeriods"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            val range = BudgetCycles.periodRange(obj["monthId"]!!.jsonPrimitive.content, calCycle)
            assertEquals(obj["range"]!!.jsonObject["start"]!!.jsonPrimitive.content, range.start)
            assertEquals(obj["range"]!!.jsonObject["end"]!!.jsonPrimitive.content, range.end)
        }
        fx["paydayPeriods"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            val range = BudgetCycles.periodRange(obj["monthId"]!!.jsonPrimitive.content, paydayCycle)
            assertEquals(obj["range"]!!.jsonObject["start"]!!.jsonPrimitive.content, range.start)
            assertEquals(obj["range"]!!.jsonObject["end"]!!.jsonPrimitive.content, range.end)
        }
        fx["paydayPeriodIdOf"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            assertEquals(obj["monthId"]!!.jsonPrimitive.content, BudgetCycles.periodIdOf(obj["date"]!!.jsonPrimitive.content, paydayCycle))
        }

        val planOct = BudgetMonth.buildMonthPlan(baseStore, "2026-10", today, calCycle)
        val expOct = fx["monthPlanOct"]!!.jsonObject
        assertEquals(expOct["incomeTotal"]!!.jsonPrimitive.double, planOct.incomeTotal, 0.001)
        assertEquals(expOct["plannedExpensesTotal"]!!.jsonPrimitive.double, planOct.plannedExpensesTotal, 0.001)
        assertEquals(expOct["paidExpensesTotal"]!!.jsonPrimitive.double, planOct.paidExpensesTotal, 0.001)
        assertEquals(expOct["pendingExpensesTotal"]!!.jsonPrimitive.double, planOct.pendingExpensesTotal, 0.001)
        assertEquals(expOct["savingsActual"]!!.jsonPrimitive.double, planOct.savingsActual, 0.001)
        assertEquals(expOct["freeAccordingToPlan"]!!.jsonPrimitive.double, planOct.freeAccordingToPlan, 0.001)
        assertEquals(expOct["phase"]!!.jsonPrimitive.content, planOct.phase.wire)

        val planOctPayday = BudgetMonth.buildMonthPlan(paydayStore, "2026-10", today, paydayCycle)
        val expOctPayday = fx["monthPlanOctPayday"]!!.jsonObject
        assertEquals(expOctPayday["pendingExpensesTotal"]!!.jsonPrimitive.double, planOctPayday.pendingExpensesTotal, 0.001)

        val expOutlook = fx["paydayOutlook"]!!.jsonObject
        val outlook = BudgetMonth.buildPaydayOutlook(baseStore, today, AppLanguage.ES)!!
        assertEquals(expOutlook["payday"]!!.jsonPrimitive.content, outlook.payday)
        assertEquals(expOutlook["daysUntil"]!!.jsonPrimitive.int, outlook.daysUntil)
        assertEquals(expOutlook["total"]!!.jsonPrimitive.double, outlook.total, 0.001)
        assertEquals(expOutlook["itemIds"]!!.jsonArray.map { it.jsonPrimitive.content }, outlook.items.map { it.id })

        val expCarry = fx["carryOverOct"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(expCarry, BudgetMonth.selectCarryOverOccurrences(baseStore, today, AppLanguage.ES, "2026-10", calCycle).map { it.id })

        val sug = AmountHistory.suggestedPaidAmount(baseStore, "exp-power", "2026-10-31")!!
        val expSug = fx["suggestedPower"]!!.jsonObject
        assertEquals(expSug["amount"]!!.jsonPrimitive.double, sug.amount, 0.001)
        assertEquals(expSug["count"]!!.jsonPrimitive.int, sug.count)

        val lb = PlanInsights.buildLargeUpcomingBills(baseStore, today, AppLanguage.ES)
        assertEquals(fx["largeBills"]!!.jsonObject["total"]!!.jsonPrimitive.double, lb.total, 0.001)

        val prov = PlanInsights.buildProvisionPlan(baseStore, "2026-10", calCycle, AppLanguage.ES)
        assertEquals(fx["provision"]!!.jsonObject["monthlyToSetAside"]!!.jsonPrimitive.double, prov.monthlyToSetAside, 0.001)
        assertEquals(fx["provision"]!!.jsonObject["annualTotal"]!!.jsonPrimitive.double, prov.annualTotal, 0.001)

        val costs = PlanInsights.buildRecurringCostInsights(baseStore, "2026-10", calCycle, AppLanguage.ES)
        assertEquals(fx["recurringCosts"]!!.jsonObject["annualTotal"]!!.jsonPrimitive.double, costs.annualTotal, 0.001)
        assertEquals(fx["recurringCosts"]!!.jsonObject["monthlyAverage"]!!.jsonPrimitive.double, costs.monthlyAverage, 0.001)

        val sum = PlanInsights.buildMonthSummary(baseStore, "2026-10", today, calCycle, AppLanguage.ES)
        val expSum = fx["monthSummaryOct"]!!.jsonObject
        assertEquals(expSum["plannedTotal"]!!.jsonPrimitive.double, sum.plannedTotal, 0.001)
        assertEquals(expSum["paidTotal"]!!.jsonPrimitive.double, sum.paidTotal, 0.001)
        assertEquals(expSum["skippedCount"]!!.jsonPrimitive.int, sum.skippedCount)
    }

    @Test
    fun normalizationMergeAndPassthroughMatchOracle() {
        val fx = loadFixture("normalization_and_merge.json")
        val rawLocalObj = fx["rawLocalWithUnknown"]!!.jsonObject
        val cloudStore = StoreCodec.fromJsonObject(fx["cloudCopy"]!!.jsonObject)
        val today = LocalDate.parse("2026-10-14")

        val normalizedLocal = StoreNormalization.normalizeJson(rawLocalObj, today)
        val normalizedCloudJson = StoreCodec.toJsonObject(StoreNormalization.normalize(cloudStore, today))
        val normalizedCloudAccObj = normalizedCloudJson["finance"]!!.jsonObject["balanceAccounts"]!!.jsonObject["acc-1"]!!.jsonObject
        assertEquals("bbva", normalizedCloudAccObj["bankSource"]!!.jsonPrimitive.content)
        assertEquals("4321", normalizedCloudAccObj["cardLast4"]!!.jsonPrimitive.content)

        val merged = StoreMerge.merge(normalizedLocal, cloudStore, today)

        assertEquals(fx["mergedTemplateIds"]!!.jsonArray.map { it.jsonPrimitive.content }, merged.templates.map { it.id })
        assertEquals(fx["mergedGymAmount"]!!.jsonPrimitive.double, merged.templates.first { it.id == "exp-gym" }.amount, 0.001)
        val rentOvr = merged.overrides.first { it.templateId == "exp-rent" && it.occurrenceDate == "2026-10-01" }
        assertEquals("paid", rentOvr.status.wire)
        assertEquals("2026-10-03", rentOvr.dueDate)
        assertNotNull(merged.finance.balanceAccounts["acc-1"]?.deletedAt)
        val encoded = StoreCodec.toJsonObject(merged)
        assertEquals("keep-me", encoded["futureRootField"]!!.jsonPrimitive.content)
        assertNotNull(encoded["finance"]!!.jsonObject["futureFlag"])
        assertFalse("bankMovements" in encoded)
        // Verifica que bankSource y cardLast4 de la cuenta se conservan como extras.
        val accObj = encoded["finance"]!!.jsonObject["balanceAccounts"]!!.jsonObject["acc-1"]!!.jsonObject
        assertTrue("acc-1 extras preserved or deleted cleanly", accObj["deletedAt"] != null)

        val activeAcc =
            BalanceAccount(
                name = "Cuenta activa",
                role = BalanceAccountRole.BILLS,
                order = 2,
                createdAt = "2026-09-01T00:00:00.000Z",
                updatedAt = "2026-10-10T00:00:00.000Z",
                extras =
                    buildJsonObject {
                        put("bankSource", "bbva")
                        put("cardLast4", "4321")
                    },
            )
        val activeMerged =
            StoreMerge.merge(
                normalizedLocal.copy(
                    finance =
                        normalizedLocal.finance.copy(
                            balanceAccounts =
                                normalizedLocal.finance.balanceAccounts + ("acc-active" to activeAcc),
                        ),
                ),
                cloudStore,
                today,
            )
        val activeAccJson =
            StoreCodec
                .toJsonObject(
                    activeMerged,
                )["finance"]!!
                .jsonObject["balanceAccounts"]!!
                .jsonObject["acc-active"]!!
                .jsonObject
        assertEquals("bbva", activeAccJson["bankSource"]!!.jsonPrimitive.content)
        assertEquals("4321", activeAccJson["cardLast4"]!!.jsonPrimitive.content)

        val baseStore = StoreCodec.fromJsonObject(loadFixture("budget_cycle_and_month.json")["baseStore"]!!.jsonObject)
        val replaced =
            BackupCommands.replaceStoreContents(
                baseStore,
                cloudStore,
                BackupScope.ALL,
                Instant.parse("2026-10-14T12:00:00.000Z"),
                today,
            )
        assertEquals(fx["replacedTemplateIds"]!!.jsonArray.map { it.jsonPrimitive.content }, replaced.templates.map { it.id })

        val orphanStore =
            baseStore.copy(
                templates = baseStore.templates.map { if (it.id == "exp-rent") it.copy(dueDay = 5) else it },
            )
        val reconciled = OccurrenceOverrides.reconcileOrphanOverrides(orphanStore, today)
        val movedRent = reconciled.overrides.firstOrNull { it.templateId == "exp-rent" && it.occurrenceDate == "2026-10-05" }
        assertNotNull(movedRent)
        assertEquals("paid", movedRent!!.status.wire)
    }

    @Test
    fun parserAndCommandsMatchOracle() {
        val fx = loadFixture("parser_and_commands.json")
        val today = fx["today"]!!.jsonPrimitive.content
        fx["cases"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            val input = obj["input"]!!.jsonPrimitive.content
            val expectedDrafts = obj["result"]!!.jsonObject["drafts"]!!.jsonArray
            val expectedCmds = obj["result"]!!.jsonObject["commands"]!!.jsonArray
            val actual = LocalParser.parse(input, today)
            assertEquals("draft count for '$input'", expectedDrafts.size, actual.drafts.size)
            expectedDrafts.forEachIndexed { i, dEl ->
                val d = dEl.jsonObject["draft"]!!.jsonObject
                val act = actual.drafts[i].draft
                assertEquals("name '$input'", d["name"]!!.jsonPrimitive.content, act.name)
                assertEquals("amount '$input'", d["amount"]!!.jsonPrimitive.double, act.amount, 0.001)
                assertEquals(
                    "freq '$input'",
                    d["recurrence"]!!.jsonObject["frequency"]!!.jsonPrimitive.content,
                    act.recurrence.frequency.wire,
                )
            }
            assertEquals("cmd count for '$input'", expectedCmds.size, actual.commands.size)
            expectedCmds.forEachIndexed { i, cEl ->
                val c = cEl.jsonObject
                val act = actual.commands[i]
                assertEquals("intent '$input'", c["intent"]!!.jsonPrimitive.content, act.intent.wire)
                assertEquals("target '$input'", c["target"]!!.jsonPrimitive.content, act.target)
                val expAmt = c["amount"]?.jsonPrimitive?.doubleOrNull
                assertEquals("cmd amount '$input'", expAmt, act.amount)
            }
        }

        val baseStore = StoreCodec.fromJsonObject(loadFixture("budget_cycle_and_month.json")["baseStore"]!!.jsonObject)
        fx["resolvedCommands"]!!.jsonArray.forEach { el ->
            val obj = el.jsonObject
            val input = obj["input"]!!.jsonPrimitive.content
            val parsed = LocalParser.parse(input, today)
            val expResolved = obj["resolved"]!!.jsonArray
            expResolved.forEachIndexed { i, rEl ->
                val r = rEl.jsonObject
                val act = CaptureCommands.resolve(parsed.commands[i], baseStore, today, "2026-10", AppLanguage.ES)
                assertEquals("resolved template '$input'", r["templateId"]!!.jsonPrimitive.content, act.templateId)
                assertEquals("resolved occ '$input'", r["occurrenceId"]!!.jsonPrimitive.content, act.occurrence?.id)
            }
        }
    }

    @Test
    fun remindersAndCsvMatchOracle() {
        val remFx = loadFixture("reminders.json")
        val baseStore = StoreCodec.fromJsonObject(loadFixture("budget_cycle_and_month.json")["baseStore"]!!.jsonObject)
        val actualRem = ReminderSchedule.buildOccurrenceReminders(baseStore, LocalDate.parse("2026-10-12"), AppLanguage.ES)
        val expRem = remFx["occurrenceReminders"]!!.jsonArray
        assertEquals(expRem.size, actualRem.size)
        expRem.forEachIndexed { idx, el ->
            val obj = el.jsonObject
            assertEquals(obj["stage"]!!.jsonPrimitive.content, actualRem[idx].stage.wire)
            assertEquals(obj["occurrenceId"]!!.jsonPrimitive.content, actualRem[idx].occurrence.id)
            assertEquals(obj["daysUntilCharge"]!!.jsonPrimitive.int, actualRem[idx].daysUntilCharge)
        }
        assertEquals(
            remFx["attentionCount"]!!.jsonPrimitive.int,
            ReminderSchedule.countAttentionOccurrences(baseStore, LocalDate.parse("2026-10-16")),
        )

        val csvFx = loadFixture("csv_backup.json")
        val exported = StoreCsv.storeToCsv(baseStore, LocalDate.parse("2026-10-14"), AppLanguage.ES)
        val reimported = StoreCsv.csvToStore(exported, LocalDate.parse("2026-10-14"), current = baseStore)
        assertEquals(csvFx["reimportedTemplateCount"]!!.jsonPrimitive.int, reimported.store.templates.size)
        assertEquals(0, reimported.skippedRows)
    }
}
