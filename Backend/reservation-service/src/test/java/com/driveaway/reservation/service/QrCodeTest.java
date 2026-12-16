package com.driveaway.reservation.service;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

/** Le QR code imprimé sur le contrat se relit bien et contient l'adresse de vérification exacte. */
class QrCodeTest {

    @Test
    void qrCodeSeRelitEtContientLUrlDeVerification() throws Exception {
        String url = "http://100.78.116.80:8080/api/reservations/contrats/verifier/K7QM4XPA9RTW2HZE";
        BufferedImage img = ContratPdfGenerator.qrImage(url);

        int[] pixels = img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(img.getWidth(), img.getHeight(), pixels)));

        assertThat(new QRCodeReader().decode(bitmap).getText()).isEqualTo(url);
    }
}
