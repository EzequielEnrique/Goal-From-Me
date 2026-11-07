package com.goalfromme

import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Shop
import com.goalfromme.engine.ShopCat
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.model.Skill
import com.goalfromme.model.Skills
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La tienda y las habilidades se muestran por secciones; estas pruebas cuidan que sigan siendo cortas y consistentes. */
class ShopAndSkillsTest {
    private fun career(): Career = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(), "AR", "Boca Juniors"), 11L,
    )

    @Test
    fun everyShopSectionHasProductsAndNoneGrowsTooLong() {
        val c = career()
        for (cat in ShopCat.entries) {
            val (available, mine) = Shop.section(c, cat)
            val n = available.size + mine.size
            assertTrue("la sección ${cat.label} está vacía", n > 0)
            // Cada sección se ve en una sola pantalla de lista. Si crece más, hay que partirla en dos (ver ShopCat).
            assertTrue("la sección ${cat.label} ya tiene $n productos: conviene partirla", n <= 10)
        }
    }

    @Test
    fun theSectionsCoverEveryProductExactlyOnce() {
        val c = career()
        val ids = ShopCat.entries.flatMap { cat -> Shop.section(c, cat).let { it.first + it.second } }.map { it.id }
        assertEquals(Shop.items(c).map { it.id }.sorted(), ids.sorted())
        assertEquals("ids repetidos", ids.size, ids.toSet().size)
    }

    @Test
    fun whatYouBuyMovesFromAvailableToOwned() {
        var c = career().let { it.copy(money = 10_000_000L) }
        val (before, ownedBefore) = Shop.section(c, ShopCat.SALUD)
        assertTrue(ownedBefore.isEmpty())
        val item = before.first()
        c = Shop.buy(c, item.id)!!.first
        val (after, ownedAfter) = Shop.section(c, ShopCat.SALUD)
        assertEquals(before.size - 1, after.size)
        assertEquals(listOf(item.id), ownedAfter.map { it.id })
        // Los productos de temporada también pasan a "ya comprado" hasta que cambia la temporada.
        val photo = Shop.section(c, ShopCat.FAMA).first.first { it.id == "photo" }
        c = Shop.buy(c, photo.id)!!.first
        assertTrue(Shop.section(c, ShopCat.FAMA).second.any { it.id == "photo" })
        assertNull("no se puede comprar dos veces en la temporada", Shop.buy(c, "photo"))
    }

    @Test
    fun clinicsHaveTheirOwnSectionAndCoachesStayInTraining() {
        val c = career()
        val clinics = Shop.items(c).filter { it.id.startsWith("clinic_") }
        assertEquals(Attr.entries.size, clinics.size)
        assertTrue(clinics.all { it.cat == ShopCat.CLINICAS })
        assertTrue(Shop.items(c).filter { it.id.startsWith("coach_") || it.id == "gps" }.all { it.cat == ShopCat.ENTRENAMIENTO })
    }

    @Test
    fun foreverItemsCostManySalariesAtAnyLevelOfPay() {
        val base = career()
        for (wage in listOf(120L, 900L, 24_000L, 400_000L)) {
            val c = base.copy(contract = base.contract.copy(monthlyWage = wage))
            for (item in Shop.items(c).filter { !it.perSeason }) {
                assertTrue("${item.id} vale ${item.price} con sueldo $wage: poco", item.price >= wage * 8)
                if (item.rentable) {
                    assertTrue("${item.id}: el alquiler (${item.rentPrice}) debe ser mucho más barato que comprarlo (${item.price})", item.rentPrice * 2 < item.price)
                    assertTrue("${item.id}: el alquiler es más de un sueldo", item.rentPrice >= wage)
                }
            }
            // Lo de temporada cuesta de uno a cuatro sueldos (las clínicas, un poco más con estadísticas altas).
            for (item in Shop.items(c).filter { it.perSeason }) {
                assertTrue("${item.id} vale ${item.price} con sueldo $wage", item.price in wage until wage * 5)
            }
        }
    }

    @Test
    fun everyForeverItemThatMattersCanAlsoBeRented() {
        val c = career()
        val ids = Shop.items(c).filter { it.rentable }.map { it.id }.toSet()
        assertTrue(ids.containsAll(listOf("social", "agent", "gps", "nutri", "physio")))
        assertTrue(Attr.entries.all { "coach_${it.name}" in ids })
        // Las compras de una vez (fotos, campaña, documental, clínicas) no se alquilan.
        assertTrue(Shop.items(c).filter { it.id == "photo" || it.id == "campaign" || it.id == "doc" || it.id.startsWith("clinic_") }.none { it.rentable })
    }

    @Test
    fun rentingGivesTheEffectForAWhileAndThenItEnds() {
        var c = career().copy(money = 10_000_000L)
        assertEquals(1f, Shop.trainMult(c).getValue(Attr.PACE), 0.001f)
        val (next, msg) = Shop.rent(c, "coach_PACE")!!
        c = next
        assertTrue(msg, msg.startsWith("Alquilaste"))
        assertEquals(Shop.RENT_MONTH, Shop.daysLeft(c, "coach_PACE"))
        // El alquiler da más que la compra para siempre, pero solo mientras dura.
        assertTrue(Shop.trainMult(c).getValue(Attr.PACE) > 1.3f)
        assertEquals(1f, Shop.trainMult(c).getValue(Attr.PASSING), 0.001f)
        assertTrue(Shop.has(c, "coach_PACE"))
        assertTrue("sigue sin ser tuyo", !Shop.owns(c, "coach_PACE"))
        // El último día todavía vale.
        val lastDay = c.copy(day = c.day + Shop.RENT_MONTH - 1)
        assertEquals(1, Shop.daysLeft(lastDay, "coach_PACE"))
        assertTrue(Shop.trainMult(lastDay).getValue(Attr.PACE) > 1.3f)
        val later = c.copy(day = c.day + Shop.RENT_MONTH)
        assertEquals(0, Shop.daysLeft(later, "coach_PACE"))
        assertEquals(1f, Shop.trainMult(later).getValue(Attr.PACE), 0.001f)
        assertTrue(!Shop.has(later, "coach_PACE"))
    }

    @Test
    fun rentingCostsMoneyAndStacksUpToTwiceTheLength() {
        var c = career().copy(money = 10_000_000L)
        val price = Shop.items(c).first { it.id == "gps" }.rentPrice
        val before = c.money
        c = Shop.rent(c, "gps")!!.first
        assertEquals(before - price, c.money)
        // Renovar suma días, pero no se puede acumular más del doble de lo que dura un alquiler.
        c = Shop.rent(c, "gps")!!.first
        assertEquals(Shop.RENT_MONTH * 2, Shop.daysLeft(c, "gps"))
        assertNull("no más de dos alquileres juntos", Shop.rent(c, "gps"))
        // Sin plata no se alquila.
        assertNull(Shop.rent(career().copy(money = 0), "gps"))
        // Lo que no se alquila, no se alquila.
        assertNull(Shop.rent(career().copy(money = 10_000_000L), "photo"))
        assertNull(Shop.rent(career().copy(money = 10_000_000L), "no_existe"))
    }

    @Test
    fun buyingForeverReplacesTheRentalAndBlocksRentingAgain() {
        var c = career().copy(money = 10_000_000L)
        c = Shop.rent(c, "nutri")!!.first
        assertEquals(3f, Shop.extraEnergy(c), 0.001f)
        c = Shop.buy(c, "nutri")!!.first
        assertEquals(0, Shop.daysLeft(c, "nutri"))
        assertEquals(2f, Shop.extraEnergy(c), 0.001f)
        assertNull("ya es tuyo: no se alquila", Shop.rent(c, "nutri"))
    }

    @Test
    fun rentedAgentAndSocialWorkThroughTheSameCallsAsOwnedOnes() {
        var c = career().copy(money = 10_000_000L)
        assertTrue(!Shop.has(c, "agent"))
        assertEquals(1f, Shop.fameMul(c), 0.001f)
        c = Shop.rent(c, "agent")!!.first
        c = Shop.rent(c, "social")!!.first
        c = Shop.rent(c, "physio")!!.first
        assertTrue(Shop.has(c, "agent"))
        assertEquals(1.6f, Shop.fameMul(c), 0.001f)
        assertEquals(2, Shop.extraHealing(c))
        assertEquals(Shop.RENT_SEASON, Shop.daysLeft(c, "agent"))
        // Pasada la temporada ya no valen.
        val after = c.copy(day = c.day + Shop.RENT_SEASON)
        assertTrue(!Shop.has(after, "agent"))
        assertEquals(1f, Shop.fameMul(after), 0.001f)
        assertEquals(0, Shop.extraHealing(after))
    }

    @Test
    fun rentalLabelsSayWhatTheyAre() {
        val c = career()
        val gps = Shop.items(c).first { it.id == "gps" }
        val agent = Shop.items(c).first { it.id == "agent" }
        assertEquals("Alquilar 28 días", Shop.rentLabel(gps, false))
        assertEquals("Renovar 28 días", Shop.rentLabel(gps, true))
        assertEquals("Alquilar una temporada", Shop.rentLabel(agent, false))
        assertEquals("Renovar una temporada", Shop.rentLabel(agent, true))
    }

    @Test
    fun savesWithoutRentalsStillLoad() {
        // Una partida vieja no tiene el campo: tiene que cargar con la lista vacía.
        val c = career()
        val json = com.goalfromme.data.SaveCodec.encode(c)
        val old = json.replace(Regex("\"rented\"\\s*:\\s*\\{\\}\\s*,?"), "")
        assertEquals(c, com.goalfromme.data.SaveCodec.decode(old))
        var rented = Shop.rent(c.copy(money = 10_000_000L), "gps")!!.first
        assertEquals(rented, com.goalfromme.data.SaveCodec.decode(com.goalfromme.data.SaveCodec.encode(rented)))
    }

    @Test
    fun nextSkillIsTheClosestOneStillLocked() {
        val p = career().player
        val next = Skills.next(p)
        assertNotNull(next)
        assertTrue(!Skills.isUnlocked(p, next!!))
        val gap = next.need - p.attr(next.attr)
        for (s in Skill.entries.filter { !Skills.isUnlocked(p, it) }) {
            assertTrue("${s.label} está más cerca que ${next.label}", s.need - p.attr(s.attr) >= gap)
        }
    }

    @Test
    fun nextSkillIsNullWhenEverythingIsUnlocked() {
        val p0 = career().player
        val maxed = p0.copy(attrs = Attr.entries.associateWith { 99f })
        assertNull(Skills.next(maxed))
        assertEquals(Skill.entries.size, Skills.unlocked(maxed).size)
    }
}
