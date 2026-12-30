// armOS uyumluluk shim'i: veri sembolleri (in6addr_any, in6addr_loopback)
    .data
    .balign 4
    .globl in6addr_any
    .type in6addr_any, %object
    .size in6addr_any, 16
in6addr_any:
    .zero 16

    .balign 4
    .globl in6addr_loopback
    .type in6addr_loopback, %object
    .size in6addr_loopback, 16
in6addr_loopback:
    .zero 15
    .byte 1
