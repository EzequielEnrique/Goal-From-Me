package com.goalfromme

import com.goalfromme.ai.isDerby
import com.goalfromme.model.Club
import com.goalfromme.model.ClubStyle
import com.goalfromme.world.Derbies
import com.goalfromme.world.RealWorld
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DerbiesTest {
    private fun real(country: String, name: String, tier: Int = 3): Club {
        val rc = RealWorld.LEAGUES.filter { it.country == country }.flatMap { it.divisions }.flatMap { it.clubs }
            .first { it.name == name }
        return Club(name.hashCode(), rc.name, rc.short, rc.city, rc.stadium, tier, 60f, 60f, ClubStyle.POSESION, 0, 0, 1L, country = country)
    }

    @Test fun `cada club de la tabla existe en su liga`() {
        for ((country, names) in Derbies.ALL) {
            val clubs = RealWorld.LEAGUES.filter { it.country == country }.flatMap { it.divisions }.flatMap { it.clubs }
            assertTrue("no hay ligas de $country", clubs.isNotEmpty())
            for (n in names) {
                val name = n.substringBefore('@')
                val city = n.substringAfter('@', "")
                assertTrue("$country: no existe $n", clubs.any { it.name == name && (city.isEmpty() || it.city == city) })
            }
        }
    }

    @Test fun `los clasicos verdaderos`() {
        val ar = "Argentina"
        assertTrue(isDerby(real(ar, "Boca Juniors"), real(ar, "River Plate")))
        assertFalse(isDerby(real(ar, "Boca Juniors"), real(ar, "Newell's Old Boys")))
        assertTrue(isDerby(real(ar, "Newell's Old Boys"), real(ar, "Rosario Central")))
        assertTrue(isDerby(real(ar, "Racing Club"), real(ar, "Independiente")))
        // Unión y Colón son clásicos aunque hoy estén en divisiones distintas (no se cruzan hasta que coincidan).
        assertTrue(isDerby(real(ar, "Unión"), real(ar, "Colón", tier = 2)))
        // Hay dos "Estudiantes": el clásico de Gimnasia es el de La Plata, no el de Caseros.
        val lp = RealWorld.LEAGUES.first { it.country == ar }.divisions.flatMap { it.clubs }.first { it.name == "Estudiantes" && it.city == "La Plata" }
        val caseros = RealWorld.LEAGUES.first { it.country == ar }.divisions.flatMap { it.clubs }.first { it.name == "Estudiantes" && it.city == "Caseros" }
        fun club(id: Int, rc: com.goalfromme.world.RealClub) = Club(id, rc.name, rc.short, rc.city, rc.stadium, 3, 60f, 60f, ClubStyle.POSESION, 0, 0, 1L, country = ar)
        assertTrue(isDerby(club(1, lp), real(ar, "Gimnasia La Plata")))
        assertFalse(isDerby(club(2, caseros), real(ar, "Gimnasia La Plata")))
        // Misma ciudad no alcanza entre clubes reales.
        assertFalse(isDerby(real(ar, "Boca Juniors"), real(ar, "Huracán")))
        assertTrue(isDerby(real("Inglaterra", "Liverpool"), real("Inglaterra", "Everton")))
        assertFalse(isDerby(real("Inglaterra", "Liverpool"), real("Inglaterra", "Chelsea")))
    }

    @Test fun `entre clubes inventados, los de la misma ciudad`() {
        fun inv(id: Int, city: String) = Club(id, "Club $id", "C$id", city, "", 1, 50f, 50f, ClubStyle.POSESION, 0, 0, id.toLong())
        assertTrue(isDerby(inv(1, "Villa Sol"), inv(2, "Villa Sol")))
        assertFalse(isDerby(inv(1, "Villa Sol"), inv(3, "Vista Mar")))
    }
}
