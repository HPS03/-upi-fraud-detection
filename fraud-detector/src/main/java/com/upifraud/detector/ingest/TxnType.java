package com.upifraud.detector.ingest;

/** PAY moves money payer -> payee. COLLECT is a payment REQUEST sent by the payee to the payer. */
public enum TxnType {
    PAY, COLLECT
}
