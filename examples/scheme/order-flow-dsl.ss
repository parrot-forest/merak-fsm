;; L1 RESTRICTED_PURE 可计算状态机配置 DSL
;; 由 SchemeFsmConfigLoader.evalConfig(..., EngineSecurityPolicy.restrictedPure(), ...) 安全求值：
;; - 禁止文件/网络/进程 I/O 与 eval/set!
;; - 允许纯函数抽象消除重复状态转换模板
(import (rnrs base) (rnrs lists))

(define (make-audit-action tag)
  `((type . "scheme-ast")
    (ast . ((import (rnrs base) (rnrs lists))
            (define (execute-action action-meta ctx)
              (list (cons 'stage ,tag)
                    (cons 'action-id (cdr (assq 'action-id action-meta)))))))))

(define (make-step from to ev tag)
  `((from . ,from)
    (to . ,to)
    (event . ,ev)
    (action . ,(make-audit-action tag))))

`((id . "approval-pipeline")
  (states . ((DRAFT . initial) (REVIEWED . normal) (APPROVED . normal) (PUBLISHED . final)))
  (transitions . ,(list
                    (make-step 'DRAFT    'REVIEWED  "SUBMIT"  "submitted")
                    (make-step 'REVIEWED 'APPROVED  "APPROVE" "approved")
                    (make-step 'APPROVED 'PUBLISHED "PUBLISH" "published"))))
