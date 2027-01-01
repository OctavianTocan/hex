#!/usr/bin/env python3
'''Bounded exact default-regex separator-run count vs early minimum scan.
Kotlin trim removes outer Unicode whitespace; all ASCII regex separators are
within that set. Actual old/new Kotlin on every UTF16 unit and synthetic
contexts verifies concrete letter/whitespace/trim/length behavior.'''
from subprocess import run
lines=['(set-logic QF_LIA)','(declare-const minimum Int)']
for i in range(24):lines.append(f'(declare-const sep{i} Bool)')
checks=0
for n in range(1,25):
    lines+=['(push)','(assert (not sep0))',f'(assert (not sep{n-1}))']
    # Trimmed nonblank text begins and ends with nonseparator. Regex split count
    # is one plus the number of completed delimiter runs between characters.
    old='(+ 1 '+' '.join(['0']+[f'(ite (and sep{i-1} (not sep{i})) 1 0)' for i in range(1,n)])+')'
    count='1';separating='false';ok='(<= minimum 1)'
    for i in range(n):
        c=f'(ite (and {separating} (not sep{i})) (+ {count} 1) {count})'
        lines.append(f'(define-fun c{i} () Int {c})');count=f'c{i}'
        lines.append(f'(define-fun h{i} () Bool (or {ok} (>= {count} minimum)))');ok=f'h{i}'
        separating=f'sep{i}'
    lines += [f'(assert (distinct (>= {old} minimum) {ok}))','(check-sat)','(pop)'];checks+=1
# Negative: counting every delimiter character rather than runs would miscount doubles.
lines+=['(push)','(assert (not sep0))','(assert sep1)','(assert sep2)','(assert (not sep3))','(assert (= minimum 3))','(assert (distinct (>= 2 minimum) (>= 3 minimum)))','(check-sat)','(pop)']
result=run(['z3','-in'],input='\n'.join(lines)+'\n',text=True,capture_output=True,check=True)
if result.stdout.splitlines()!=['unsat']*checks+['sat']:raise SystemExit(result.stdout+result.stderr)
print(f'{checks} bounded separator-run/minimum equivalence obligations UNSAT; 1 doubled-delimiter negative SAT')
