package org.example

import jakarta.mail.*
import jakarta.mail.internet.*
import java.util.Properties

object EmailService {
    fun sendEmail(to: String, subject: String, bodyHtml: String) {
        val host = System.getenv("SMTP_HOST") ?: "smtp.mailtrap.io"
        val port = System.getenv("SMTP_PORT") ?: "2525"
        val user = System.getenv("SMTP_USER") ?: ""
        val pass = System.getenv("SMTP_PASS") ?: ""

        if (user.isBlank() || pass.isBlank()) {
            println("Aviso SMTP: Variables de entorno SMTP_USER/SMTP_PASS no configuradas. Simulando envío de correo a $to con asunto: '$subject'")
            return
        }

        try {
            val props = Properties().apply {
                put("mail.smtp.auth", "true")
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.host", host)
                put("mail.smtp.port", port)
            }

            val session = Session.getInstance(props, object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication {
                    return PasswordAuthentication(user, pass)
                }
            })

            val message = MimeMessage(session).apply {
                setFrom(InternetAddress("noreply@agrocafe.com"))
                setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
                setSubject(subject, "UTF-8")
                setContent(bodyHtml, "text/html; charset=utf-8")
            }

            Transport.send(message)
            println("Correo enviado exitosamente a $to via SMTP ($host:$port)")
        } catch (e: Exception) {
            println("Error enviando correo SMTP a $to: ${e.localizedMessage}")
        }
    }
}
