package com.opentune.app.data.sync

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phones making random changes, with random faults on the way and clocks that disagree, must end up
 * with the same library. Each seed always does the same, so a failure can be repeated:
 * `-e melofySeed 17`. `-e melofyFrom 100 -e melofySeeds 50` runs other ones.
 */
@RunWith(AndroidJUnit4::class)
class SyncRandomTest {

    private val arguments = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun phonesThatChangeAtRandomEndUpTheSame() {
        val one = arguments.getString("melofySeed")?.toInt()
        val seeds = one?.let { it..it } ?: arguments.getString("melofyFrom").let { from -> (from?.toInt() ?: 0).let { it until it + (arguments.getString("melofySeeds")?.toInt() ?: 25) } }
        seeds.forEach(::run)
    }

    private fun run(seed: Int) {
        val random = Random(seed)
        var time = 1_800_000_000_000L - 40L * 86_400_000
        val postgres = arguments.getString("melofyPostgres")?.toInt()
        val cloud: CloudLibrary = postgres?.let(::PostgresCloud) ?: FakeCloud { time }
        // Postgres is a user's for ever, so each run is another one's.
        val user = if (postgres == null) "sam" else "00000000-0000-4000-a000-%04x%08x".format(seed, System.nanoTime().toInt())
        val skew = listOf(0L, -90_000L, 5_000L)
        val phones = List(if (seed % 3 == 0) 3 else 2) { SyncPhone(context, cloud, user = null, now = time) }
        val log = ArrayList<String>()
        try {
            // Some were used for a while before anybody signed in.
            val signIn = phones.map { random.nextInt(0, 40) }
            repeat(260) { step ->
                time += random.nextLong(1, if (random.nextInt(12) == 0) 86_400_000 else 20_000)
                val which = random.nextInt(phones.size)
                val phone = phones[which]
                phone.library.now = time + skew[which]
                if (step >= signIn[which]) phone.signIn(user, email = null)
                val said = act(phone, random)
                log += "$step phone $which $said"
                phone.checkSound()
            }
            repeat(3) { phones.forEachIndexed { i, phone ->
                time += 1_000
                phone.library.now = time + skew[i]
                phone.signIn(user, email = null)
                phone.line.next = { Fault.NONE }
                phone.sync()
                phone.checkSound()
            } }
            phones.forEach { assertEquals("everything was sent", 0, it.waiting()) }
            val fresh = SyncPhone(context, cloud, user, time)
            fresh.sync()
            phones.forEachIndexed { i, phone -> assertEquals("phone $i, seed $seed", fresh.everything(), phone.everything()) }
            assertEquals("seed $seed", 0, fresh.waiting())
            fresh.close()
        } catch (e: AssertionError) {
            log.takeLast(260).forEach { Log.i("SyncRandomTest", "seed $seed: $it") }
            throw e
        } finally {
            phones.forEach { it.close() }
        }
    }

    private fun act(phone: SyncPhone, random: Random): String {
        val key = "r${random.nextInt(14)}"
        val list = phone.playlists().map { it.substringBefore('|') }.randomOrNull(random)
        val songs = list?.let(phone::songs).orEmpty()
        val what = random.nextInt(100)
        return when {
            what < 30 -> {
                phone.line.next = { if (random.nextInt(5) == 0) Fault.entries[random.nextInt(1, 5)] else Fault.NONE }
                "sync: ${phone.sync()}"
            }
            what < 40 -> "star $key".also { phone.star(key) }
            what < 48 -> "unstar $key".also { phone.unstar(key) }
            what < 54 || list == null -> "create ${phone.create("P${random.nextInt(4)}", *Array(random.nextInt(4)) { "r${random.nextInt(14)}" })}"
            what < 60 -> "rename $list".also { phone.rename(list, "N${random.nextInt(100)}") }
            what < 64 -> "delete $list".also { phone.delete(list) }
            what < 80 || songs.size < 2 -> "add $key to $list".also { phone.add(list, key) }
            what < 88 -> songs.random(random).let { song -> "remove $song from $list".also { phone.remove(list, song) } }
            else -> {
                val song = songs.random(random)
                val after = (songs - song + null).random(random)
                "move $song after $after in $list".also { phone.move(list, song, after) }
            }
        }
    }
}
