;; L0 DATA_ONLY 静态状态机定义（零求值，仅由 Reader.readDatum 解析，严禁内联可执行代码）
;; 支持完整行注释与块注释，无需 JSON 转义；动作通过预注册脚本 ID 引用
((id . "order-flow")
 (states . ((INIT . initial) (PAID . normal) (SHIPPED . final) (CANCELLED . final)))
 (transitions . (
   ((from . INIT)
    (to . PAID)
    (event . "PAY")
    (condition . ((type . "rule") (expression . "amount > 0")))
    (action . ((type . "scheme") (script . "order-pay-audit"))))
   ((from . PAID)
    (to . SHIPPED)
    (event . "SHIP")
    (action . ((type . "scheme") (script . "order-ship-audit"))))
   ((from . INIT)
    (to . CANCELLED)
    (event . "CANCEL")))))
