package main

import "fmt"

type step struct {
	name string
	run  func() error
}

// runSteps 顺序执行安装/卸载步骤，并通过事件向网页推送进度。
func (s *Setup) runSteps(steps []step) string {
	total := len(steps)
	if total == 0 {
		return ""
	}
	for i, st := range steps {
		base := float64(i) / float64(total)
		s.emit(Progress{
			Index:    i,
			Total:    total,
			Step:     st.name,
			State:    "active",
			Fraction: base,
			Message:  "正在" + st.name + "…",
		})
		if err := st.run(); err != nil {
			s.emit(Progress{
				Index:    i,
				Total:    total,
				Step:     st.name,
				State:    "failed",
				Fraction: base,
				Message:  err.Error(),
			})
			return err.Error()
		}
		s.emit(Progress{
			Index:    i,
			Total:    total,
			Step:     st.name,
			State:    "done",
			Fraction: float64(i+1) / float64(total),
			Message:  fmt.Sprintf("已完成：%s", st.name),
		})
	}
	return ""
}
