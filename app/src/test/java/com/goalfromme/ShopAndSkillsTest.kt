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
