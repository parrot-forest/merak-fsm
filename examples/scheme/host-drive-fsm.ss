;; 纯 Scheme 宿主脚本：通过 MerakFsmSchemeLauncher 零 Java 启动并驱动 Merak-FSM
;; 用法：java -cp ... merak.fsm.scheme.MerakFsmSchemeLauncher examples/scheme/host-drive-fsm.ss
(import (rnrs) (merak fsm))

;; 1) 纯 Scheme 定义状态机（状态转换事件由内联 Scheme Guard / Action 驱动）
(define order-machine
  (fsm-define
   '((id . "scheme-hosted-order")
     (states . ((CREATED . initial)
                (PAID . normal)
                (SHIPPED . final)))
     (transitions
      . (((from . CREATED)
          (to . PAID)
          (event . "PAY"))
         ((from . PAID)
          (to . SHIPPED)
          (event . "SHIP")))))))

;; 2) 创建状态机实例并触发事件流转
(fsm-create order-machine "ORD-1001" '((buyer . "alice") (amount . 299)))
(define r1 (fsm-fire order-machine "ORD-1001" "ev-1" "PAY" '((channel . "card"))))
(define r2 (fsm-fire order-machine "ORD-1001" "ev-2" "SHIP" '((carrier . "EXPRESS"))))
(define snap (fsm-get order-machine "ORD-1001"))

(display "PAY result  : ") (display r1) (newline)
(display "SHIP result : ") (display r2) (newline)
(display "Final state : ") (display snap) (newline)
