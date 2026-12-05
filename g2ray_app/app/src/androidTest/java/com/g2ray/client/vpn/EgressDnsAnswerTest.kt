package com.g2ray.client.vpn

import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.minidns.dnsmessage.DnsMessage
import org.minidns.dnsmessage.Question
import org.minidns.record.A
import org.minidns.record.CNAME
import org.minidns.record.Record

internal val egressDnsQuestion = Question("example.com", Record.TYPE.A, Record.CLASS.IN)

internal fun answersEgressQuery(packet: ByteArray, id: Int): Boolean {
    val reply = try {
        DnsMessage(packet)
    } catch (_: IOException) {
        return false
    }
    if (reply.id != id || !reply.qr || reply.truncated || reply.opcode != DnsMessage.OPCODE.QUERY ||
        reply.responseCode != DnsMessage.RESPONSE_CODE.NO_ERROR || reply.questions != listOf(egressDnsQuestion)) {
        return false
    }
    var owner = egressDnsQuestion.name
    val visited = mutableSetOf(owner)
    while (true) {
        val records = reply.answerSection.filter { it.name == owner && it.clazz == Record.CLASS.IN }
        if (records.any { it.payloadData is A }) return true
        val alias = records.mapNotNull { (it.payloadData as? CNAME)?.target }.distinct().singleOrNull() ?: return false
        if (!visited.add(alias)) return false
        owner = alias
    }
}

class EgressDnsAnswerTest {
    private val id = 42
    private val question = egressDnsQuestion
    private val address = A(192, 0, 2, 10)

    private fun reply(question: Question, vararg records: Record<*>) =
        DnsMessage.builder().setQrFlag(true).setId(id).setQuestion(question).addAnswers(records.toList()).build().toArray()

    @Test fun completeAnswerCanBeDirectOrFollowAnAlias() {
        val direct = Record("example.com", Record.TYPE.A, Record.CLASS.IN, 30, address, false)
        val alias = Record("example.com", Record.TYPE.CNAME, Record.CLASS.IN, 30, CNAME("alias.example.com"), false)
        val indirect = Record("alias.example.com", Record.TYPE.A, Record.CLASS.IN, 30, address, false)
        assertTrue(answersEgressQuery(reply(question, direct), id))
        assertTrue(answersEgressQuery(reply(question, indirect, alias), id))
    }

    @Test fun partialUnrelatedAndMismatchedRepliesCannotPass() {
        val record = Record("example.com", Record.TYPE.A, Record.CLASS.IN, 30, address, false)
        val valid = reply(question, record)
        assertFalse(answersEgressQuery(valid.copyOf(12), id))
        assertFalse(answersEgressQuery(valid.copyOf(valid.size - 1), id))
        assertFalse(answersEgressQuery(valid, id + 1))
        assertFalse(answersEgressQuery(reply(Question("example.net", Record.TYPE.A), record), id))
        val unrelated = Record("example.net", Record.TYPE.A, Record.CLASS.IN, 30, address, false)
        assertFalse(answersEgressQuery(reply(question, unrelated), id))
    }
}
