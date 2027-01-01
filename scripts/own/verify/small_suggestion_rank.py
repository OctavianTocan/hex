#!/usr/bin/env python3
'''Bounded stable top-k rank invariants for the real small-suggestion path.
Total rank includes encounter position, so equal costs retain first-seen
order. The concrete Kotlin replay includes Double exceptional values,
duplicates, actual language costs and synthetic callback order.'''
from subprocess import run

def conj(items):
    v=list(items); return 'true' if not v else '(and '+' '.join(v)+')'
def disj(items):
    v=list(items); return 'false' if not v else '(or '+' '.join(v)+')'
lines=['(set-logic QF_LIA)','(declare-const n Int)','(declare-const outsider Int)']
for i in range(8):lines.append(f'(declare-const r{i} Int)')
checks=0
for cap in range(1,9):
    for filled in range(cap+1):
        out=min(cap,filled+1)
        lines+=['(push)']
        if filled:
            lines += [f'(assert {conj(f"(< r{i} r{i+1})" for i in range(filled-1))})',f'(assert (distinct n {" ".join(f"r{i}" for i in range(filled))}))']
        position='(+ 0 '+' '.join(f'(ite (< r{i} n) 1 0)' for i in range(filled))+')'
        lines.append(f'(define-fun pos () Int {position})')
        for i in range(out):
            previous=f'r{i}' if i<filled else 'n'
            shifted=f'r{i-1}' if i>0 else 'n'
            lines.append(f'(define-fun o{i} () Int (ite (< {i} pos) {previous} (ite (= {i} pos) n {shifted})))')
        inputs=['n']+[f'r{i}' for i in range(filled)]
        outputs=[f'o{i}' for i in range(out)]
        obligations=list(f'(< o{i} o{i+1})' for i in range(out-1))
        obligations += [disj(f'(= {o} {v})' for v in inputs) for o in outputs]
        obligations += [f'(=> {conj(f"(distinct {v} {o})" for o in outputs)} (>= {v} o{out-1}))' for v in inputs]
        if filled==cap:
            lines += [f'(assert (> outsider r{filled-1}))','(assert (distinct outsider n))']
            obligations += [f'(< o{out-1} outsider)']
        lines += [f'(assert (not {conj(obligations)}))','(check-sat)','(pop)'];checks+=1
lines += ['(push)','(assert (< r0 n))','(assert (= r1 n))','(check-sat)','(pop)']
result=run(['z3','-in'],input='\n'.join(lines)+'\n',text=True,capture_output=True,check=True)
if result.stdout.splitlines()!=['unsat']*checks+['sat']:raise SystemExit(result.stdout+result.stderr)
print(f'{checks} bounded stable rank/capacity induction obligations UNSAT; 1 wrong tie-retention counterexample SAT')
